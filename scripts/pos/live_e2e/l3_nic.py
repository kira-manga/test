#!/usr/bin/env python3
"""Cross-platform L3 IPv4 packet NIC adapter for Ukkera POS cross-job live E2E.

Provides a unified raw IPv4 packet send/receive interface across all 5 OSes:
  - Linux (`posapp` netns veth) & Android (`uilan0` TAP) & macOS/iOS (`feth81` BPF):
      Uses ui-test-actions' battle-tested `frame-port` binary (2-byte big-endian length-prefixed
      Ethernet frames over stdin/stdout) + pure-Python ARP responder + IPv4/TCP/UDP checksum fixer.
  - Windows (`Ethernet` single NIC):
      Uses Microsoft-signed WinDivert 2.2.2 (`WinDivert.dll` + `WinDivert64.sys`) at
      WINDIVERT_LAYER_NETWORK to intercept outbound IPv4 packets to remote 192.168.137.x peers
      and inject inbound IPv4 packets directly into the Windows TCP/IP stack without adding any
      competing network adapter or assigning the peer IP locally.
"""

from __future__ import annotations

import asyncio
import ctypes
from ipaddress import IPv4Address
import struct
import subprocess
import threading
from typing import Callable

MDNS_IP = IPv4Address("224.0.0.251").packed
MDNS_MAC = b"\x01\x00\x5e\x00\x00\xfb"
BROADCAST_MAC = b"\xff\xff\xff\xff\xff\xff"


def _ones_complement_checksum(data: bytes | bytearray | memoryview) -> int:
    total = 0
    length = len(data)
    i = 0
    end = length & ~1
    while i < end:
        total += (data[i] << 8) | data[i + 1]
        i += 2
    if length & 1:
        total += data[length - 1] << 8
    while total >> 16:
        total = (total & 0xFFFF) + (total >> 16)
    return (~total) & 0xFFFF


def fix_ipv4_checksums(raw: bytes) -> bytes:
    """Recompute IPv4 header + TCP/UDP transport checksums so veth/NIC offloads never drop frames."""
    if len(raw) < 20 or (raw[0] >> 4) != 4:
        return raw
    ihl = (raw[0] & 0x0F) * 4
    total_len = (raw[2] << 8) | raw[3]
    if ihl < 20 or total_len < ihl or total_len > len(raw):
        return raw
    pkt = bytearray(raw[:total_len])
    # IPv4 header checksum
    pkt[10] = 0
    pkt[11] = 0
    ip_sum = _ones_complement_checksum(memoryview(pkt)[:ihl])
    pkt[10] = (ip_sum >> 8) & 0xFF
    pkt[11] = ip_sum & 0xFF

    proto = pkt[9]
    l4_len = total_len - ihl
    if proto == 6 and l4_len >= 20:
        # TCP checksum
        pkt[ihl + 16] = 0
        pkt[ihl + 17] = 0
        pseudo = bytes(pkt[12:20]) + struct.pack("!BBH", 0, 6, l4_len)
        tcp_sum = _ones_complement_checksum(pseudo + bytes(pkt[ihl:total_len]))
        pkt[ihl + 16] = (tcp_sum >> 8) & 0xFF
        pkt[ihl + 17] = tcp_sum & 0xFF
    elif proto == 17 and l4_len >= 8:
        # UDP checksum
        pkt[ihl + 6] = 0
        pkt[ihl + 7] = 0
        pseudo = bytes(pkt[12:20]) + struct.pack("!BBH", 0, 17, l4_len)
        udp_sum = _ones_complement_checksum(pseudo + bytes(pkt[ihl:total_len]))
        if udp_sum == 0:
            udp_sum = 0xFFFF
        pkt[ihl + 6] = (udp_sum >> 8) & 0xFF
        pkt[ihl + 7] = udp_sum & 0xFF
    return bytes(pkt)


def synthetic_mac(ip_bytes: bytes) -> bytes:
    """Deterministic locally-administered unicast MAC derived from IPv4 octets."""
    return bytes([0x02, 0x55, ip_bytes[0], ip_bytes[1], ip_bytes[2], ip_bytes[3]])


def parse_mac(text: str | None) -> bytes | None:
    if not text:
        return None
    cleaned = text.strip().replace("-", ":")
    parts = cleaned.split(":")
    if len(parts) != 6:
        return None
    try:
        return bytes(int(p, 16) for p in parts)
    except ValueError:
        return None


def is_permitted_ipv4(pkt: bytes, allowed_src: set[bytes] | None, allowed_dst: set[bytes]) -> bool:
    if len(pkt) < 20 or (pkt[0] >> 4) != 4:
        return False
    ihl = (pkt[0] & 0x0F) * 4
    total_len = (pkt[2] << 8) | pkt[3]
    if ihl < 20 or total_len < ihl or total_len > len(pkt):
        return False
    # Reject fragmented IPv4 packets
    if ((pkt[6] << 8) | pkt[7]) & 0x3FFF:
        return False
    src = pkt[12:16]
    dst = pkt[16:20]
    if allowed_src is not None and src not in allowed_src:
        return False
    proto = pkt[9]
    if dst in allowed_dst and proto in (1, 6, 17):
        return True
    if proto == 17 and dst == MDNS_IP and total_len >= ihl + 8:
        src_port, dst_port = struct.unpack("!HH", pkt[ihl:ihl + 4])
        return dst_port == 5353 or src_port == 5353
    return False


class BaseL3Nic:
    def start(self, loop: asyncio.AbstractEventLoop, on_outbound_ipv4: Callable[[bytes], None]) -> None:
        raise NotImplementedError

    def inject_ipv4(self, ipv4_bytes: bytes) -> None:
        raise NotImplementedError

    def close(self) -> None:
        raise NotImplementedError


class FramePortL3Nic(BaseL3Nic):
    """L2 Ethernet frame-port adapter for Linux veth, Android TAP (uilan0), and macOS/iOS feth81."""

    def __init__(
        self,
        frame_port_bin: str,
        ifname: str,
        local_ip: str,
        peer_ips: list[str],
        guest_mac: str | None = None,
        use_sudo: bool = True,
    ):
        self.frame_port_bin = frame_port_bin
        self.ifname = ifname
        self.local_ip = IPv4Address(local_ip).packed
        self.peer_ips = {IPv4Address(ip).packed for ip in peer_ips}
        self.guest_mac: bytes | None = parse_mac(guest_mac)
        self.use_sudo = use_sudo
        self._proc: subprocess.Popen[bytes] | None = None
        self._write_lock = threading.Lock()
        self._reader_thread: threading.Thread | None = None
        self._closed = False
        self._tcp_trace_count = 0

    def _trace_tcp_ctrl(self, direction: str, pkt: bytes) -> None:
        if self._tcp_trace_count >= 120 or len(pkt) < 20 or pkt[9] != 6:
            return
        ihl = (pkt[0] & 0x0F) * 4
        if len(pkt) < ihl + 14:
            return
        sport, dport = struct.unpack("!HH", pkt[ihl:ihl + 4])
        flags = pkt[ihl + 13]
        if flags & 0x07:  # SYN (0x02), RST (0x04), FIN (0x01)
            self._tcp_trace_count += 1
            fl = "".join(c for bit, c in ((0x02, "S"), (0x10, "A"), (0x04, "R"), (0x01, "F")) if flags & bit)
            print(
                f"[l3_nic:windivert:{direction}] TCP {IPv4Address(pkt[12:16])}:{sport} -> "
                f"{IPv4Address(pkt[16:20])}:{dport} flags={fl} len={len(pkt)}",
                flush=True,
            )
        self.arp_replies_sent = 0

    def _write_frame(self, frame: bytes) -> None:
        proc = self._proc
        if proc is None or proc.stdin is None or self._closed:
            return
        if not 14 <= len(frame) <= 1514:
            return
        header = struct.pack("!H", len(frame))
        with self._write_lock:
            try:
                proc.stdin.write(header + frame)
                proc.stdin.flush()
            except Exception:
                pass

    def _read_exact(self, stream, n: int) -> bytes | None:
        chunks = bytearray()
        while len(chunks) < n:
            part = stream.read(n - len(chunks))
            if not part:
                return None
            chunks.extend(part)
        return bytes(chunks)

    def _handle_ethernet_frame(
        self,
        frame: bytes,
        loop: asyncio.AbstractEventLoop,
        on_outbound_ipv4: Callable[[bytes], None],
    ) -> None:
        if len(frame) < 14:
            return
        ethertype = (frame[12] << 8) | frame[13]
        if ethertype == 0x0806 and len(frame) >= 42:
            # ARP request from local guest asking for one of our bridged remote peers
            if frame[14:22] == b"\x00\x01\x08\x00\x06\x04\x00\x01":
                sha = frame[22:28]
                spa = frame[28:32]
                tpa = frame[38:42]
                if spa == self.local_ip and tpa in self.peer_ips:
                    self.guest_mac = sha
                    peer_mac = synthetic_mac(tpa)
                    reply = (
                        sha
                        + peer_mac
                        + b"\x08\x06"
                        + b"\x00\x01\x08\x00\x06\x04\x00\x02"
                        + peer_mac
                        + tpa
                        + sha
                        + spa
                    )
                    self._write_frame(reply)
                    self.arp_replies_sent += 1
            return

        if ethertype != 0x0800 or len(frame) < 34:
            return
        ipv4 = frame[14:]
        if (ipv4[0] >> 4) != 4:
            return
        if ipv4[12:16] == self.local_ip:
            self.guest_mac = frame[6:12]
        if not is_permitted_ipv4(ipv4, {self.local_ip}, self.peer_ips):
            return
        fixed = fix_ipv4_checksums(ipv4)
        loop.call_soon_threadsafe(on_outbound_ipv4, fixed)

    def start(self, loop: asyncio.AbstractEventLoop, on_outbound_ipv4: Callable[[bytes], None]) -> None:
        cmd = (["sudo", "-n"] if self.use_sudo else []) + [self.frame_port_bin, self.ifname]
        self._proc = subprocess.Popen(
            cmd,
            stdin=subprocess.PIPE,
            stdout=subprocess.PIPE,
            stderr=subprocess.PIPE,
            bufsize=0,
        )
        assert self._proc.stdout is not None
        ready = self._read_exact(self._proc.stdout, 2)
        if ready != b"\x00\x00":
            err = self._proc.stderr.read().decode("utf-8", errors="replace") if self._proc.stderr else ""
            raise RuntimeError(f"frame-port failed to open {self.ifname}: ready={ready!r} stderr={err!r}")

        def reader_loop() -> None:
            assert self._proc is not None and self._proc.stdout is not None
            stdout = self._proc.stdout
            while not self._closed:
                hdr = self._read_exact(stdout, 2)
                if hdr is None:
                    break
                length, = struct.unpack("!H", hdr)
                if length == 0 or length > 1514:
                    continue
                frame = self._read_exact(stdout, length)
                if frame is None:
                    break
                self._handle_ethernet_frame(frame, loop, on_outbound_ipv4)

        self._reader_thread = threading.Thread(target=reader_loop, name=f"l3-frame-port-{self.ifname}", daemon=True)
        self._reader_thread.start()
        print(
            f"[l3_nic:frame-port] Attached if={self.ifname} local={IPv4Address(self.local_ip)} "
            f"peers={[str(IPv4Address(p)) for p in sorted(self.peer_ips)]} "
            f"guest_mac={self.guest_mac.hex(':') if self.guest_mac else 'auto'}",
            flush=True,
        )

    def inject_ipv4(self, ipv4_bytes: bytes) -> None:
        if not is_permitted_ipv4(ipv4_bytes, self.peer_ips, {self.local_ip}):
            return
        fixed = fix_ipv4_checksums(ipv4_bytes)
        src_ip = fixed[12:16]
        dst_ip = fixed[16:20]
        dst_mac = MDNS_MAC if dst_ip == MDNS_IP else (self.guest_mac or BROADCAST_MAC)
        src_mac = synthetic_mac(src_ip)
        self._write_frame(dst_mac + src_mac + b"\x08\x00" + fixed)

    def close(self) -> None:
        self._closed = True
        proc = self._proc
        self._proc = None
        if proc is not None:
            try:
                if proc.stdin:
                    proc.stdin.close()
            except Exception:
                pass
            try:
                proc.terminate()
                proc.wait(timeout=3)
            except Exception:
                try:
                    proc.kill()
                except Exception:
                    pass


class _WinDivertAddress(ctypes.Structure):
    _fields_ = [
        ("Timestamp", ctypes.c_int64),
        ("BitFlags", ctypes.c_uint32),
        ("Reserved2", ctypes.c_uint32),
        ("IfIdx", ctypes.c_uint32),
        ("SubIfIdx", ctypes.c_uint32),
        ("Reserved3", ctypes.c_uint8 * 56),
    ]


class WinDivertL3Nic(BaseL3Nic):
    """Windows single-NIC WinDivert 2.2.2 L3 IPv4 packet bridge."""

    INVALID_HANDLE_VALUE = ctypes.c_void_p(-1).value
    WINDIVERT_LAYER_NETWORK = 0
    WINDIVERT_SHUTDOWN_BOTH = 3

    def __init__(
        self,
        dll_path: str,
        if_index: int,
        local_ip: str,
        peer_ips: list[str],
    ):
        self.dll_path = dll_path
        self.if_index = int(if_index)
        self.local_ip_str = local_ip
        self.peer_ip_strs = list(peer_ips)
        self.local_ip = IPv4Address(local_ip).packed
        self.peer_ips = {IPv4Address(ip).packed for ip in peer_ips}
        self._dll = None
        self._handle = None
        self._send_lock = threading.Lock()
        self._snat_lock = threading.Lock()
        # Maps (ip_proto, local_port) -> original Azure host IPv4 bytes for unbound Windows sockets
        # when the private 192.168.137.x alias has skipassource=true.
        self._snat_flows: dict[tuple[int, int], bytes] = {}
        self._reader_thread: threading.Thread | None = None
        self._closed = False
        self._tcp_trace_count = 0

    def _trace_tcp_ctrl(self, direction: str, pkt: bytes) -> None:
        if self._tcp_trace_count >= 120 or len(pkt) < 20 or pkt[9] != 6:
            return
        ihl = (pkt[0] & 0x0F) * 4
        if len(pkt) < ihl + 14:
            return
        sport, dport = struct.unpack("!HH", pkt[ihl:ihl + 4])
        flags = pkt[ihl + 13]
        if flags & 0x07:  # SYN (0x02), RST (0x04), FIN (0x01)
            self._tcp_trace_count += 1
            fl = "".join(c for bit, c in ((0x02, "S"), (0x10, "A"), (0x04, "R"), (0x01, "F")) if flags & bit)
            print(
                f"[l3_nic:windivert:{direction}] TCP {IPv4Address(pkt[12:16])}:{sport} -> "
                f"{IPv4Address(pkt[16:20])}:{dport} flags={fl} len={len(pkt)}",
                flush=True,
            )

    def start(self, loop: asyncio.AbstractEventLoop, on_outbound_ipv4: Callable[[bytes], None]) -> None:
        assert ctypes.sizeof(_WinDivertAddress) == 80, f"Unexpected WINDIVERT_ADDRESS size {ctypes.sizeof(_WinDivertAddress)}"
        dll = ctypes.WinDLL(self.dll_path, use_last_error=True)
        dll.WinDivertOpen.argtypes = [ctypes.c_char_p, ctypes.c_int, ctypes.c_int16, ctypes.c_uint64]
        dll.WinDivertOpen.restype = ctypes.c_void_p
        dll.WinDivertRecv.argtypes = [
            ctypes.c_void_p,
            ctypes.c_void_p,
            ctypes.c_uint,
            ctypes.POINTER(ctypes.c_uint),
            ctypes.POINTER(_WinDivertAddress),
        ]
        dll.WinDivertRecv.restype = ctypes.c_int
        dll.WinDivertSend.argtypes = [
            ctypes.c_void_p,
            ctypes.c_void_p,
            ctypes.c_uint,
            ctypes.POINTER(ctypes.c_uint),
            ctypes.POINTER(_WinDivertAddress),
        ]
        dll.WinDivertSend.restype = ctypes.c_int
        dll.WinDivertHelperCalcChecksums.argtypes = [
            ctypes.c_void_p,
            ctypes.c_uint,
            ctypes.POINTER(_WinDivertAddress),
            ctypes.c_uint64,
        ]
        dll.WinDivertHelperCalcChecksums.restype = ctypes.c_int
        dll.WinDivertShutdown.argtypes = [ctypes.c_void_p, ctypes.c_int]
        dll.WinDivertShutdown.restype = ctypes.c_int
        dll.WinDivertClose.argtypes = [ctypes.c_void_p]
        dll.WinDivertClose.restype = ctypes.c_int

        peer_expr = " or ".join(f"ip.DstAddr == {ip}" for ip in self.peer_ip_strs)
        flt = (
            f"outbound and ip and ("
            f"({peer_expr}) or "
            f"(ip.SrcAddr == {self.local_ip_str} and ip.DstAddr == 224.0.0.251 and udp.DstPort == 5353))"
        )
        handle = dll.WinDivertOpen(flt.encode("ascii"), self.WINDIVERT_LAYER_NETWORK, 0, 0)
        if not handle or handle == self.INVALID_HANDLE_VALUE:
            err = ctypes.get_last_error()
            raise RuntimeError(f"WinDivertOpen failed (winerr={err}) filter={flt!r}")
        self._dll = dll
        self._handle = handle

        def recv_loop() -> None:
            buf = (ctypes.c_ubyte * 65535)()
            recv_len = ctypes.c_uint(0)
            addr = _WinDivertAddress()
            while not self._closed:
                ok = dll.WinDivertRecv(handle, buf, 65535, ctypes.byref(recv_len), ctypes.byref(addr))
                if not ok:
                    if self._closed:
                        break
                    err = ctypes.get_last_error()
                    if err in (995, 6, 232):  # ERROR_OPERATION_ABORTED / INVALID_HANDLE / NO_DATA
                        break
                    continue
                n = recv_len.value
                if n < 20:
                    continue
                # Ensure valid checksums before sending across bridge
                dll.WinDivertHelperCalcChecksums(buf, n, ctypes.byref(addr), 0)
                pkt = bytes(buf[:n])
                if pkt[12:16] != self.local_ip and pkt[16:20] in self.peer_ips:
                    # Unbound Windows socket sourced from Azure host IP (due to skipassource=true):
                    # rewrite SrcAddr -> self.local_ip and remember (proto, sport) for reply reverse-NAT.
                    ihl = (pkt[0] & 0x0F) * 4
                    proto = pkt[9]
                    if ihl >= 20 and len(pkt) >= ihl + 4 and proto in (6, 17):
                        sport, = struct.unpack("!H", pkt[ihl:ihl + 2])
                        with self._snat_lock:
                            self._snat_flows[(proto, sport)] = pkt[12:16]
                        ba = bytearray(pkt)
                        ba[12:16] = self.local_ip
                        pkt = fix_ipv4_checksums(bytes(ba))
                if not is_permitted_ipv4(pkt, {self.local_ip}, self.peer_ips):
                    continue
                self._trace_tcp_ctrl("OUT", pkt)
                loop.call_soon_threadsafe(on_outbound_ipv4, pkt)

        self._reader_thread = threading.Thread(target=recv_loop, name="l3-windivert-recv", daemon=True)
        self._reader_thread.start()
        print(
            f"[l3_nic:windivert] Attached IfIdx={self.if_index} local={self.local_ip_str} "
            f"peers={self.peer_ip_strs}",
            flush=True,
        )

    def inject_ipv4(self, ipv4_bytes: bytes) -> None:
        if self._closed or self._dll is None or self._handle is None:
            return
        if not is_permitted_ipv4(ipv4_bytes, self.peer_ips, {self.local_ip}):
            return
        pkt = ipv4_bytes
        if pkt[16:20] == self.local_ip:
            ihl = (pkt[0] & 0x0F) * 4
            proto = pkt[9]
            if ihl >= 20 and len(pkt) >= ihl + 4 and proto in (6, 17):
                dport, = struct.unpack("!H", pkt[ihl + 2:ihl + 4])
                with self._snat_lock:
                    orig_src = self._snat_flows.get((proto, dport))
                if orig_src is not None:
                    ba = bytearray(pkt)
                    ba[16:20] = orig_src
                    pkt = bytes(ba)
        fixed = fix_ipv4_checksums(pkt)
        self._trace_tcp_ctrl("IN", fixed)
        n = len(fixed)
        buf = (ctypes.c_ubyte * n).from_buffer_copy(fixed)
        addr = _WinDivertAddress()
        # Layer=0 (NETWORK), Event=0 (NETWORK_PACKET), Outbound=0 (INBOUND!), IPv6=0
        addr.BitFlags = 0
        addr.IfIdx = self.if_index
        addr.SubIfIdx = 0
        sent = ctypes.c_uint(0)
        with self._send_lock:
            self._dll.WinDivertHelperCalcChecksums(buf, n, ctypes.byref(addr), 0)
            self._dll.WinDivertSend(self._handle, buf, n, ctypes.byref(sent), ctypes.byref(addr))

    def close(self) -> None:
        self._closed = True
        handle = self._handle
        dll = self._dll
        self._handle = None
        if handle is not None and dll is not None:
            try:
                dll.WinDivertShutdown(handle, self.WINDIVERT_SHUTDOWN_BOTH)
            except Exception:
                pass
            try:
                dll.WinDivertClose(handle)
            except Exception:
                pass
