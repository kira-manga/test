#!/usr/bin/env python3
"""Assemble a jpackage-compatible UkkeraPOS.app for macOS on a Linux runner.

Matches Compose Desktop / JDK 21 jpackage layout:
  UkkeraPOS.app/Contents/Info.plist, PkgInfo
  UkkeraPOS.app/Contents/MacOS/UkkeraPOS            (jpackageapplauncher from macOS jdk.jpackage.jmod)
  UkkeraPOS.app/Contents/app/                       (jars, UkkeraPOS.cfg, libskiko-macos-<arch>.dylib)
  UkkeraPOS.app/Contents/runtime/Contents/Home/     (cross-jlinked macOS JDK 21 runtime)
  UkkeraPOS.app/Contents/runtime/Contents/Info.plist
  UkkeraPOS.app/Contents/runtime/Contents/MacOS/libjli.dylib
"""
from __future__ import annotations

import argparse
import json
import os
import plistlib
import re
import shutil
import struct
import subprocess
import sys
import tempfile
import zipfile
from pathlib import Path

ARCH_MAP = {
    "macos-arm64": ("arm64", ("aarch64", "arm64"), 0x0100000C),  # CPU_TYPE_ARM64
    "macos-x64": ("x64", ("x86_64", "amd64"), 0x01000007),       # CPU_TYPE_X86_64
}


def fail(msg: str) -> None:
    sys.exit(f"assemble-macos-desktop: {msg}")


def parse_jdk_release(home: Path) -> dict[str, str]:
    rel = home / "release"
    if not rel.is_file():
        fail(f"missing release file in JDK home: {home}")
    out: dict[str, str] = {}
    for line in rel.read_text(encoding="utf-8").splitlines():
        if "=" in line:
            k, v = line.split("=", 1)
            out[k.strip()] = v.strip().strip('"')
    return out


def verify_macho_arch(path: Path, expected_cputype: int) -> None:
    data = path.read_bytes()[:12]
    if len(data) < 8:
        fail(f"truncated Mach-O binary: {path}")
    magic = struct.unpack("<I", data[:4])[0]
    if magic == 0xFEEDFACF:  # MH_MAGIC_64 (little-endian)
        cputype = struct.unpack("<I", data[4:8])[0]
        if cputype != expected_cputype:
            fail(f"Mach-O arch mismatch in {path}: got 0x{cputype:x}, expected 0x{expected_cputype:x}")
    elif magic in (0xBEBAFECA, 0xCAFEBABE):  # FAT binary
        return
    else:
        fail(f"not a Mach-O binary: {path} (magic=0x{magic:08x})")


def numeric_version(version: str) -> str:
    m = re.match(r"^(\d+)\.(\d+)\.(\d+)", version)
    if not m or int(m.group(1)) == 0:
        fail(f"macOS bundle version must be MAJOR.MINOR.PATCH with MAJOR > 0: {version}")
    return ".".join(m.groups())


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--content", type=Path, required=True)
    parser.add_argument("--launch", type=Path, required=True)
    parser.add_argument("--linux-jdk", type=Path, required=True)
    parser.add_argument("--mac-jdk", type=Path, required=True)
    parser.add_argument("--out", type=Path, required=True)
    parser.add_argument("--p2pkit-mac-dylib", type=Path, default=None)
    parser.add_argument("--p2pkit-mac-policy", type=str, default="")
    parser.add_argument("--p2pkit-mac-team-id", type=str, default="")
    args = parser.parse_args()

    launch = json.loads(args.launch.read_text(encoding="utf-8"))
    target = launch["target"]
    if target not in ARCH_MAP:
        fail(f"unsupported target: {target}")
    arch, expected_jdk_arches, expected_cputype = ARCH_MAP[target]
    app_name = launch["packageName"]

    linux_home = args.linux_jdk.resolve()
    mac_root = args.mac_jdk.resolve()
    mac_home = mac_root / "Contents" / "Home" if (mac_root / "Contents" / "Home").is_dir() else mac_root

    linux_rel = parse_jdk_release(linux_home)
    mac_rel = parse_jdk_release(mac_home)
    if linux_rel.get("JAVA_RUNTIME_VERSION") != mac_rel.get("JAVA_RUNTIME_VERSION"):
        fail(
            f"Linux jlink JDK ({linux_rel.get('JAVA_RUNTIME_VERSION')}) and macOS jmods "
            f"({mac_rel.get('JAVA_RUNTIME_VERSION')}) must come from the exact same Temurin build"
        )
    if mac_rel.get("OS_NAME") != "Darwin" or mac_rel.get("OS_ARCH") not in expected_jdk_arches:
        fail(f"macOS JDK does not match {target}: OS_NAME={mac_rel.get('OS_NAME')} OS_ARCH={mac_rel.get('OS_ARCH')}")

    out_dir = args.out.resolve()
    app = out_dir / f"{app_name}.app"
    if app.exists():
        shutil.rmtree(app)
    contents = app / "Contents"
    for sub in ("MacOS", "Resources", "app", "runtime/Contents/MacOS"):
        (contents / sub).mkdir(parents=True, exist_ok=True)

    # Copy staged jars.
    src_app = args.content / "app"
    dst_app = contents / "app"
    for entry in sorted(src_app.iterdir()):
        dst = dst_app / entry.name
        if entry.is_dir():
            shutil.copytree(entry, dst)
        else:
            shutil.copy2(entry, dst)

    classpath = launch["classpath"]
    for jar in classpath:
        if not (dst_app / jar).is_file():
            fail(f"classpath jar missing from staged content: {jar}")

    # Verify the LaunchAgent plist template is bundled inside the desktop jar (DesktopMacServiceAgent contract).
    template_found = False
    for jar in classpath:
        jar_path = dst_app / jar
        if jar_path.suffix == ".jar":
            with zipfile.ZipFile(jar_path) as zf:
                if any(n.endswith("com.ukkera.pos.master.plist.template") for n in zf.namelist()):
                    template_found = True
                    break
    if not template_found:
        fail("com.ukkera.pos.master.plist.template not found in any staged jar")

    # Extract Skiko macOS native dylib next to the jars.
    skiko_dylib = f"libskiko-macos-{arch}.dylib"
    skiko_jars = [j for j in classpath if j.startswith(f"skiko-awt-runtime-macos-{arch}")]
    if len(skiko_jars) != 1:
        fail(f"expected exactly 1 skiko-awt-runtime-macos-{arch} jar, found: {skiko_jars}")
    with zipfile.ZipFile(dst_app / skiko_jars[0]) as zf:
        names = set(zf.namelist())
        if skiko_dylib not in names:
            fail(f"{skiko_jars[0]} does not contain {skiko_dylib}")
        for member in (skiko_dylib, f"{skiko_dylib}.sha256"):
            if member in names:
                (dst_app / member).write_bytes(zf.read(member))
    verify_macho_arch(dst_app / skiko_dylib, expected_cputype)

    # Optional P2pKit macOS native LAN binding dylib (MacLanBinding IP_BOUND_IF + MacBonjour).
    p2pkit_jvm_opts: list[str] = []
    if args.p2pkit_mac_dylib is not None:
        if arch != "arm64":
            fail(f"--p2pkit-mac-dylib is only supported for arm64 (got {arch})")
        if not args.p2pkit_mac_dylib.is_file():
            fail(f"P2pKit macOS dylib not found: {args.p2pkit_mac_dylib}")
        native_dir = dst_app / "resources" / "p2pkit-native" / "macos-arm64"
        native_dir.mkdir(parents=True, exist_ok=True)
        os.chmod(dst_app / "resources", 0o755)
        os.chmod(dst_app / "resources" / "p2pkit-native", 0o755)
        os.chmod(native_dir, 0o755)
        dst_p2p_dylib = native_dir / "libp2pkit_lan_socket.dylib"
        shutil.copyfile(args.p2pkit_mac_dylib, dst_p2p_dylib)
        os.chmod(dst_p2p_dylib, 0o755)
        verify_macho_arch(dst_p2p_dylib, expected_cputype)
        if args.p2pkit_mac_policy:
            p2pkit_jvm_opts.append(f"-Ddev.p2pkit.lan.macos.installedPolicy={args.p2pkit_mac_policy}")
        if args.p2pkit_mac_team_id:
            p2pkit_jvm_opts.append(f"-Ddev.p2pkit.lan.macos.expectedTeamId={args.p2pkit_mac_team_id}")

    # Generate jpackage-compatible .cfg file.
    version = numeric_version(launch["version"])
    java_options = [
        f"-Djpackage.app-version={version}",
        *launch.get("jvmArgs", []),
        *p2pkit_jvm_opts,
        "-Dcompose.application.configure.swing.globals=true",
        "-Dskiko.library.path=$APPDIR",
    ]
    cfg_lines = ["[Application]"]
    cfg_lines += [f"app.classpath=$APPDIR/{jar}" for jar in classpath]
    cfg_lines += [f"app.mainclass={launch['mainClass']}", "", "[JavaOptions]"]
    cfg_lines += [f"java-options={opt}" for opt in java_options]
    (dst_app / f"{app_name}.cfg").write_text("\n".join(cfg_lines) + "\n", encoding="utf-8")

    # Cross-jlink minimal macOS JRE from the matched Temurin macOS jmods.
    modules = sorted(set(launch["modules"]))
    with tempfile.TemporaryDirectory(prefix="pos-jlink-", dir=out_dir) as scratch:
        scratch_dir = Path(scratch)
        runtime_img = scratch_dir / "runtime"
        subprocess.run(
            [
                str(linux_home / "bin" / "jlink"),
                "--module-path",
                str(mac_home / "jmods"),
                "--add-modules",
                ",".join(modules),
                "--output",
                str(runtime_img),
                "--strip-debug",
                "--no-header-files",
                "--no-man-pages",
                "--strip-native-commands",
            ],
            check=True,
        )
        libjvm = runtime_img / "lib" / "server" / "libjvm.dylib"
        if not libjvm.is_file():
            fail("cross-jlinked macOS runtime is missing lib/server/libjvm.dylib")
        verify_macho_arch(libjvm, expected_cputype)
        shutil.move(str(runtime_img), contents / "runtime" / "Contents" / "Home")

        # Extract the genuine OpenJDK macOS jpackageapplauncher from jdk.jpackage.jmod.
        jpkg_dir = scratch_dir / "jpackage"
        subprocess.run(
            [
                str(linux_home / "bin" / "jmod"),
                "extract",
                "--dir",
                str(jpkg_dir),
                str(mac_home / "jmods" / "jdk.jpackage.jmod"),
            ],
            check=True,
        )
        res_dir = jpkg_dir / "classes" / "jdk" / "jpackage" / "internal" / "resources"
        launcher = res_dir / "jpackageapplauncher"
        if not launcher.is_file():
            fail(f"macOS jpackageapplauncher not found in jdk.jpackage.jmod under {res_dir}")
        dst_launcher = contents / "MacOS" / app_name
        shutil.copyfile(launcher, dst_launcher)
        os.chmod(dst_launcher, 0o755)
        verify_macho_arch(dst_launcher, expected_cputype)
        for aux in sorted(res_dir.glob("libjpackageapplauncher*")):
            dst_aux = contents / "MacOS" / aux.name
            shutil.copyfile(aux, dst_aux)
            os.chmod(dst_aux, 0o755)

    # Copy libjli.dylib into runtime bundle MacOS dir (jpackageapplauncher expects it here).
    jli_candidates = [
        mac_root / "Contents" / "MacOS" / "libjli.dylib",
        mac_home / "lib" / "libjli.dylib",
    ]
    jli_src = next((p for p in jli_candidates if p.is_file()), None)
    if jli_src is None:
        fail(f"libjli.dylib not found in macOS JDK {mac_root}")
    dst_jli = contents / "runtime" / "Contents" / "MacOS" / "libjli.dylib"
    shutil.copyfile(jli_src, dst_jli)
    os.chmod(dst_jli, 0o755)
    verify_macho_arch(dst_jli, expected_cputype)

    with (contents / "runtime" / "Contents" / "Info.plist").open("wb") as fh:
        plistlib.dump(
            {
                "CFBundleDevelopmentRegion": "English",
                "CFBundleExecutable": "libjli.dylib",
                "CFBundleIdentifier": f"{launch['bundleId']}.runtime",
                "CFBundleInfoDictionaryVersion": "7.0",
                "CFBundleName": "Java Runtime Image",
                "CFBundlePackageType": "BNDL",
                "CFBundleShortVersionString": "1.0",
                "CFBundleSignature": "????",
                "CFBundleVersion": "1.0",
            },
            fh,
        )

    with (contents / "Info.plist").open("wb") as fh:
        plistlib.dump(
            {
                "LSMinimumSystemVersion": launch["minimumSystemVersion"],
                "CFBundleDevelopmentRegion": "English",
                "CFBundleAllowMixedLocalizations": True,
                "CFBundleExecutable": app_name,
                "CFBundleIdentifier": launch["bundleId"],
                "CFBundleInfoDictionaryVersion": "6.0",
                "CFBundleName": app_name,
                "CFBundlePackageType": "APPL",
                "CFBundleShortVersionString": version,
                "CFBundleSignature": "????",
                "LSApplicationCategoryType": launch.get("appCategory", "public.app-category.business"),
                "CFBundleVersion": version,
                "NSHumanReadableCopyright": launch.get("copyright", "(c) 2026 Ukkera"),
                "NSHighResolutionCapable": True,
                "NSLocalNetworkUsageDescription": launch.get(
                    "localNetworkUsageDescription",
                    "Ukkera POS connects to the approved local branch Master and paired POS devices on your local network.",
                ),
                "NSBonjourServices": launch.get("bonjourServices", ["_p2pkit2._tcp"]),
            },
            fh,
        )
    (contents / "PkgInfo").write_bytes(b"APPL????")

    print(
        f"POS_MACOS_APP_ASSEMBLED app={app} arch={arch} bundle_id={launch['bundleId']} "
        f"modules={','.join(modules)} jars={len(classpath)}"
    )
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
