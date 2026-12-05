#!/usr/bin/env python3
"""Static, standard-library-only validator for the E3-008 compatibility erratum.

This validator is independent of application code and of the v3 design validator.
It reads the frozen ``vectors.json`` and ``manifest.json`` in this directory and
reconstructs every literal vector from the public declarations and target
grammar.  It does not verify signatures, native context, Keychain behaviour,
code-signing trust, installed packaging or any runtime result.

Exit status: 0 = all static checks pass; 1 = a check failed.
"""

from __future__ import annotations

import argparse
import hashlib
import json
import os
import re
import sys
import unicodedata
from typing import Any

# ---------------------------------------------------------------------------
# Contract constants (public declarations; no application import)
# ---------------------------------------------------------------------------

PROFILE_V1 = "ukkera.installation/self-owned-local-p256/v1"
PROFILE_V2 = "ukkera.installation/self-owned-local-p256/v2"

DOM_V1 = {
    "preparation": "native-preparation/v1",
    "signing_body": "signed-body/v1",
    "signed_document": "signed-document/v1",
}
DOM_V2 = {
    "target": "native-target/v2",
    "preparation": "native-preparation/v2",
    "signing_body": "signed-body/v2",
    "signed_document": "signed-document/v2",
}
ROLE_V1 = 3
ROLE_V2 = "INSTALLED_NATIVE_IDENTITY_PREPARATION_V2"
PURPOSE_V1 = "PREPARE_ORIGINAL_NATIVE_KEYS_ONLY_NO_ROOM_AUTHORITY"
PURPOSE_V2 = "BIND_INSTALLED_NATIVE_IDENTITY_ONLY_NO_KEY_OR_ROOM_AUTHORITY"

V2_KINDS = (
    "WINDOWS_PACKAGED_APP_V1",
    "WINDOWS_SERVICE_V1",
    "WINDOWS_PACKAGED_SERVICE_V1",
    "MACOS_SERVICE_V1",
    "MACOS_UI_V1",
    "IOS_ACTIVE_APP_V1",
)
V2_FACTORIES = (
    "WINDOWS_UI",
    "WINDOWS_SERVICE",
    "WINDOWS_PACKAGED_SERVICE",
    "MACOS_UI",
    "MACOS_SERVICE",
    "IOS_ACTIVE_APP",
)
COORD_ORDER = (
    "allocationId",
    "organizationId",
    "companyId",
    "branchId",
    "installationId",
    "assignmentId",
    "deviceId",
    "storageInstanceId",
    "storageKeyId",
    "pepperKeyId",
    "targetSigningKeyId",
    "firstActorId",
)

# The exact historical Kotlin common trim set, frozen as literals.
# Derivation: kotlin.text.Char.isWhitespace() = Unicode Zs/Zl/Zp plus the
# Cc ranges U+0009..U+000D and U+001C..U+001F.  U+0085, U+180E, U+200B and
# U+FEFF are deliberately absent.  U+001C..U+001F are in the set even though
# the legacy label also forbids them as C0 controls.
TRIM_SET = frozenset(
    [0x0009, 0x000A, 0x000B, 0x000C, 0x000D]
    + [0x001C, 0x001D, 0x001E, 0x001F]
    + [0x0020, 0x00A0, 0x1680]
    + list(range(0x2000, 0x200B))
    + [0x2028, 0x2029, 0x202F, 0x205F, 0x3000]
)
TRIM_CHARS = "".join(chr(cp) for cp in sorted(TRIM_SET))

HEX64_RE = re.compile(r"[0-9a-f]{64}")
UUID_RE = re.compile(
    r"[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}"
)
TEAM_RE = re.compile(r"[A-Z0-9]{10}")
PACKAGE_RE = re.compile(r"[A-Za-z0-9.\-]+")
PUBLISHER_RE = re.compile(r"[a-hj-km-np-tv-z0-9]{13}", re.IGNORECASE)
BUNDLE_RE = re.compile(r"[A-Za-z0-9.\-]+")
APP_GROUP_RE = re.compile(r"([A-Za-z0-9]{10})\.(.+)")
SERVICE_SID_RE = re.compile(r"S-1-5-80-(?:[0-9]+-){4}[0-9]+")
GENERAL_SID_RE = re.compile(r"S-1-[0-9]+(?:-[0-9]+){1,15}")
RESERVED = {
    ".",
    "..",
    "con",
    "prn",
    "aux",
    "nul",
    "com1",
    "com2",
    "com3",
    "com4",
    "com5",
    "com6",
    "com7",
    "com8",
    "com9",
    "lpt1",
    "lpt2",
    "lpt3",
    "lpt4",
    "lpt5",
    "lpt6",
    "lpt7",
    "lpt8",
    "lpt9",
}
RESERVED_PREFIXES = tuple(name + "." for name in RESERVED if name not in (".", ".."))


class Refuse(Exception):
    def __init__(self, code: str):
        super().__init__(code)
        self.code = code


class Reader:
    def __init__(self, data: bytes):
        self.data = data
        self.pos = 0

    def take(self, n: int) -> bytes:
        if n < 0 or self.pos + n > len(self.data):
            raise Refuse("REFUSE_TRUNCATED")
        out = self.data[self.pos : self.pos + n]
        self.pos += n
        return out

    def int(self) -> int:
        raw = self.take(4)
        n = int.from_bytes(raw, "big", signed=False)
        if n > 0x7FFFFFFF:
            raise Refuse("REFUSE_NONNEGATIVE")
        return n

    def long(self) -> int:
        raw = self.take(8)
        n = int.from_bytes(raw, "big", signed=False)
        if n > 0x7FFFFFFFFFFFFFFF:
            raise Refuse("REFUSE_NONNEGATIVE")
        return n

    def field(self) -> bytes:
        n = self.int()
        return self.take(n)

    def string_bytes(self) -> bytes:
        return self.field()

    def string(self) -> str:
        raw = self.string_bytes()
        try:
            return raw.decode("utf-8", "strict")
        except UnicodeDecodeError:
            raise Refuse("REFUSE_ENCODING")

    def finish(self) -> None:
        if self.pos != len(self.data):
            raise Refuse("REFUSE_TRAILING")


# ---------------------------------------------------------------------------
# Primitive encoders
# ---------------------------------------------------------------------------


def i32(n: int) -> bytes:
    return int(n).to_bytes(4, "big", signed=False)


def i64(n: int) -> bytes:
    return int(n).to_bytes(8, "big", signed=False)


def fld(b: bytes) -> bytes:
    return i32(len(b)) + b


def s(value: str | bytes) -> bytes:
    raw = value.encode("utf-8") if isinstance(value, str) else value
    return fld(raw)


def frame(profile: str, domain: str, body: bytes) -> bytes:
    return s(profile) + s(domain) + body


def sha256_hex(b: bytes) -> str:
    return hashlib.sha256(b).hexdigest()


def canonical_decimal(x: str) -> bool:
    return x == "0" or not x.startswith("0")


def utf16_units(text: str) -> int:
    return sum(2 if ord(ch) > 0xFFFF else 1 for ch in text)


# ---------------------------------------------------------------------------
# Field grammar
# ---------------------------------------------------------------------------


def legacy_label_error(raw: bytes) -> str | None:
    """Return the first applicable legacy label refusal code, or None.

    Precedence is normative in ERRATUM.md section 3:
    byte cap -> empty -> strict UTF-8 -> UTF-16 unit cap -> forbidden C0/DEL
    -> trim/nonblank -> accept.
    """
    if len(raw) > 640:
        return "REFUSE_OVERSIZE"
    if len(raw) == 0:
        return "REFUSE_ENCODING"
    try:
        text = raw.decode("utf-8", "strict")
    except UnicodeDecodeError:
        return "REFUSE_ENCODING"
    if any(0xD800 <= ord(ch) <= 0xDFFF for ch in text):
        return "REFUSE_ENCODING"
    if utf16_units(text) > 160:
        return "REFUSE_OVERSIZE"
    if any(ord(ch) <= 0x1F or ord(ch) == 0x7F for ch in text):
        return "REFUSE_ENCODING"
    stripped = text.strip(TRIM_CHARS)
    if stripped != text or not stripped:
        return "REFUSE_GRAMMAR"
    return None


def check_legacy_label(raw: bytes) -> str:
    code = legacy_label_error(raw)
    if code:
        raise Refuse(code)
    return raw.decode("utf-8", "strict")


def v2_label_error(raw: bytes) -> str | None:
    """v3 strict label grammar, unchanged: 1..640 UTF-8 bytes, no Cc/Cf."""
    if len(raw) > 640:
        return "REFUSE_OVERSIZE"
    if len(raw) == 0:
        return "REFUSE_ENCODING"
    try:
        text = raw.decode("utf-8", "strict")
    except UnicodeDecodeError:
        return "REFUSE_ENCODING"
    if any(unicodedata.category(ch) in ("Cc", "Cf") for ch in text):
        return "REFUSE_ENCODING"
    return None


def check_v2_label(raw: bytes) -> str:
    code = v2_label_error(raw)
    if code:
        raise Refuse(code)
    return raw.decode("utf-8", "strict")


def signing_identifier_error(raw: bytes) -> str | None:
    """Strict macOS signing identifier (v3 grammar, reaffirmed).

    Empty/over-255/forbidden code point/quote/backslash are field-grammar
    refusals; invalid UTF-8 is a wire-encoding refusal.
    """
    if len(raw) == 0:
        return "REFUSE_GRAMMAR"
    try:
        text = raw.decode("utf-8", "strict")
    except UnicodeDecodeError:
        return "REFUSE_ENCODING"
    if not 1 <= len(raw) <= 255:
        return "REFUSE_GRAMMAR"
    if any(unicodedata.category(ch) in ("Cc", "Cf") for ch in text):
        return "REFUSE_GRAMMAR"
    if '"' in text or "\\" in text:
        return "REFUSE_GRAMMAR"
    return None


def check_signing_identifier(raw: bytes) -> str:
    code = signing_identifier_error(raw)
    if code:
        raise Refuse(code)
    return raw.decode("utf-8", "strict")


def is_package_string(v: str, lo: int, hi: int) -> bool:
    if not lo <= len(v) <= hi or not PACKAGE_RE.fullmatch(v):
        return False
    low = v.lower()
    if low in RESERVED or low.startswith("xn--") or ".xn--" in low:
        return False
    if any(low.startswith(prefix) for prefix in RESERVED_PREFIXES):
        return False
    return not low.endswith(".")


def is_pfn(v: str) -> bool:
    if not 17 <= len(v) <= 64 or v.count("_") != 1:
        return False
    name, pub = v.split("_")
    return is_package_string(name, 3, 50) and bool(PUBLISHER_RE.fullmatch(pub))


def is_aumid(v: str) -> bool:
    if not 20 <= len(v) <= 129 or v.count("!") != 1:
        return False
    pfn, rel = v.split("!")
    if not is_pfn(pfn) or not is_package_string(rel, 1, 64):
        return False
    return v.split("!", 1)[0].lower() == pfn.lower()


def is_service_sid(v: str) -> bool:
    if not 18 <= len(v) <= 63 or not SERVICE_SID_RE.fullmatch(v):
        return False
    return all(
        canonical_decimal(part) and int(part) <= 0xFFFFFFFF
        for part in v[len("S-1-5-80-") :].split("-")
    )


def is_general_sid(v: str) -> bool:
    if not 7 <= len(v) <= 184 or not GENERAL_SID_RE.fullmatch(v):
        return False
    parts = v[4:].split("-")
    return (
        canonical_decimal(parts[0])
        and int(parts[0]) <= 281_474_976_710_655
        and all(
            canonical_decimal(part) and int(part) <= 0xFFFFFFFF
            for part in parts[1:]
        )
    )


def is_bundle_id(v: str) -> bool:
    if not 1 <= len(v) <= 255 or not BUNDLE_RE.fullmatch(v):
        return False
    return not (v.startswith(".") or v.endswith(".") or ".." in v)


def is_app_id_group(group: str, bundle: str) -> bool:
    if not 12 <= len(group) <= 266:
        return False
    match = APP_GROUP_RE.fullmatch(group)
    if not match:
        return False
    return is_bundle_id(match.group(2)) and match.group(2).lower() == bundle.lower()


# ---------------------------------------------------------------------------
# Builders
# ---------------------------------------------------------------------------


def build_legacy_target(target: dict[str, Any]) -> bytes:
    return (
        s(target["applicationId"])
        + i32(target["applicationUid"])
        + s(target["apkSignerSha256"])
        + s(target["androidIdCommitment"])
    )


def build_legacy_body(
    profile: dict[str, Any], branch_raw: bytes | None = None, target: dict[str, Any] | None = None
) -> bytes:
    common = profile["common"]
    auth = common["authority"]
    coords = common["coordinates"]
    target = target or profile["target"]
    out = s(auth["rootId"]) + s(auth["rootDocumentDigest"]) + s(auth["issuerId"])
    out += s(auth["delegationDigest"]) + s(auth["installerId"])
    out += i64(common["installerRevision"]) + i64(common["delegationRevision"])
    out += b"".join(s(coords[key]) for key in COORD_ORDER)
    out += i64(common["serial"]) + fld(bytes.fromhex(auth["nonceHex"]))
    out += build_legacy_target(target)
    branch = branch_raw if branch_raw is not None else common["branchName"].encode("utf-8")
    out += fld(branch) + i32(common["protection"]) + s(common["preparationPurpose"])
    return out


def build_legacy_record(profile: dict[str, Any], branch_raw: bytes | None = None) -> bytes:
    return frame(PROFILE_V1, DOM_V1["preparation"], build_legacy_body(profile, branch_raw))


def build_legacy_signing(profile: dict[str, Any], record: bytes | None = None) -> bytes:
    record = record if record is not None else build_legacy_record(profile)
    return frame(PROFILE_V1, DOM_V1["signing_body"], i32(ROLE_V1) + fld(record))


def build_legacy_envelope(
    profile: dict[str, Any], record: bytes | None = None, signature_hex: str | None = None
) -> bytes:
    record = record if record is not None else build_legacy_record(profile)
    sig = bytes.fromhex(signature_hex or profile["syntheticSignatureHex"])
    return frame(
        PROFILE_V1,
        DOM_V1["signed_document"],
        i32(ROLE_V1) + fld(record) + fld(sig),
    )


def build_v2_identity(kind: str, identity: dict[str, Any], signing_raw: bytes | None = None) -> bytes:
    if kind == "WINDOWS_PACKAGED_APP_V1":
        return s(identity["packageFamilyName"]) + s(identity["applicationUserModelId"])
    if kind == "WINDOWS_SERVICE_V1":
        return s(identity["serviceSid"]) + s(identity["serviceAccountSid"])
    if kind == "WINDOWS_PACKAGED_SERVICE_V1":
        return (
            s(identity["packageFamilyName"])
            + s(identity["applicationUserModelId"])
            + s(identity["serviceSid"])
            + s(identity["serviceAccountSid"])
        )
    if kind in ("MACOS_SERVICE_V1", "MACOS_UI_V1"):
        signing = (
            signing_raw
            if signing_raw is not None
            else identity["signingIdentifier"].encode("utf-8")
        )
        return (
            fld(signing)
            + s(identity["teamIdentifier"])
            + s(identity["designatedRequirementSha256"])
        )
    if kind == "IOS_ACTIVE_APP_V1":
        return s(identity["bundleIdentifier"]) + s(identity["appIdGroup"])
    raise ValueError(kind)


def build_v2_target(
    kind: str,
    identity: dict[str, Any],
    profile_id: str = PROFILE_V2,
    domain: str = DOM_V2["target"],
    format_version: int = 2,
    kind_raw: bytes | None = None,
    signing_raw: bytes | None = None,
) -> bytes:
    kind_bytes = kind_raw if kind_raw is not None else s(kind)
    return (
        s(profile_id)
        + s(domain)
        + i32(format_version)
        + kind_bytes
        + build_v2_identity(kind, identity, signing_raw=signing_raw)
    )


def build_v2_body(
    profile: dict[str, Any],
    kind: str,
    identity: dict[str, Any],
    branch_raw: bytes | None = None,
    signing_raw: bytes | None = None,
    target: bytes | None = None,
    target_kind_raw: bytes | None = None,
) -> bytes:
    common = profile["common"]
    auth = common["authority"]
    coords = common["coordinates"]
    target = (
        target
        if target is not None
        else build_v2_target(
            kind,
            identity,
            kind_raw=target_kind_raw,
            signing_raw=signing_raw,
        )
    )
    out = s(PROFILE_V2) + s(DOM_V2["preparation"]) + i32(2)
    out += s(auth["rootId"]) + s(auth["rootDocumentDigest"]) + s(auth["issuerId"])
    out += s(auth["delegationDigest"]) + s(auth["installerId"])
    out += i64(common["installerRevision"]) + i64(common["delegationRevision"])
    out += b"".join(s(coords[key]) for key in COORD_ORDER)
    out += i64(common["serial"]) + fld(bytes.fromhex(auth["nonceHex"]))
    out += fld(target)
    branch = branch_raw if branch_raw is not None else common["branchName"].encode("utf-8")
    out += fld(branch) + s(common["preparationPurpose"])
    return out


def build_v2_record(
    profile: dict[str, Any],
    kind: str,
    identity: dict[str, Any],
    branch_raw: bytes | None = None,
    signing_raw: bytes | None = None,
    target: bytes | None = None,
    target_kind_raw: bytes | None = None,
) -> bytes:
    return build_v2_body(
        profile,
        kind,
        identity,
        branch_raw=branch_raw,
        signing_raw=signing_raw,
        target=target,
        target_kind_raw=target_kind_raw,
    )


def build_v2_signing(
    profile: dict[str, Any], record: bytes, role_tag_raw: bytes | None = None
) -> bytes:
    tag = role_tag_raw if role_tag_raw is not None else ROLE_V2.encode("utf-8")
    return frame(PROFILE_V2, DOM_V2["signing_body"], fld(tag) + fld(record))


def build_v2_envelope(
    profile: dict[str, Any],
    record: bytes,
    role_tag_raw: bytes | None = None,
    signature_hex: str | None = None,
) -> bytes:
    tag = role_tag_raw if role_tag_raw is not None else ROLE_V2.encode("utf-8")
    sig = bytes.fromhex(signature_hex or profile["syntheticSignatureHex"])
    return frame(
        PROFILE_V2,
        DOM_V2["signed_document"],
        fld(tag) + fld(record) + fld(sig),
    )


# ---------------------------------------------------------------------------
# Parsers
# ---------------------------------------------------------------------------


def parse_legacy_target(data: bytes) -> dict[str, Any]:
    r = Reader(data)
    app = r.string()
    if not 1 <= len(app) <= 255 or not re.fullmatch(r"[A-Za-z0-9._]+", app):
        raise Refuse("REFUSE_GRAMMAR")
    uid = r.int()
    signer = r.string()
    if not HEX64_RE.fullmatch(signer):
        raise Refuse("REFUSE_GRAMMAR")
    commitment = r.string()
    if not HEX64_RE.fullmatch(commitment):
        raise Refuse("REFUSE_GRAMMAR")
    r.finish()
    return {
        "applicationId": app,
        "applicationUid": uid,
        "apkSignerSha256": signer,
        "androidIdCommitment": commitment,
    }


def parse_legacy_record(data: bytes) -> dict[str, Any]:
    if len(data) > 65024:
        raise Refuse("REFUSE_OVERSIZE")
    r = Reader(data)
    if r.string() != PROFILE_V1:
        raise Refuse("REFUSE_PROFILE_UNSUPPORTED")
    if r.string() != DOM_V1["preparation"]:
        raise Refuse("REFUSE_DOMAIN")
    root = r.string()
    if not UUID_RE.fullmatch(root):
        raise Refuse("REFUSE_GRAMMAR")
    root_digest = r.string()
    if not HEX64_RE.fullmatch(root_digest):
        raise Refuse("REFUSE_GRAMMAR")
    issuer = r.string()
    if not UUID_RE.fullmatch(issuer):
        raise Refuse("REFUSE_GRAMMAR")
    delegation = r.string()
    if not HEX64_RE.fullmatch(delegation):
        raise Refuse("REFUSE_GRAMMAR")
    installer = r.string()
    if not UUID_RE.fullmatch(installer):
        raise Refuse("REFUSE_GRAMMAR")
    installer_rev = r.long()
    delegation_rev = r.long()
    coords = []
    for _ in range(12):
        value = r.string()
        if not UUID_RE.fullmatch(value):
            raise Refuse("REFUSE_GRAMMAR")
        coords.append(value)
    if len(set(coords)) != 12:
        raise Refuse("REFUSE_DUPLICATE_COORDINATE")
    serial = r.long()
    nonce = r.field()
    if len(nonce) != 32:
        raise Refuse("REFUSE_GRAMMAR")
    app = r.string()
    if not 1 <= len(app) <= 255 or not re.fullmatch(r"[A-Za-z0-9._]+", app):
        raise Refuse("REFUSE_GRAMMAR")
    uid = r.int()
    signer = r.string()
    if not HEX64_RE.fullmatch(signer):
        raise Refuse("REFUSE_GRAMMAR")
    commitment = r.string()
    if not HEX64_RE.fullmatch(commitment):
        raise Refuse("REFUSE_GRAMMAR")
    branch_raw = r.string_bytes()
    check_legacy_label(branch_raw)
    protection = r.int()
    if protection not in (0, 1, 2):
        raise Refuse("REFUSE_GRAMMAR")
    purpose = r.string()
    if purpose != PURPOSE_V1:
        raise Refuse("REFUSE_GRAMMAR")
    r.finish()
    return {
        "target": {
            "applicationId": app,
            "applicationUid": uid,
            "apkSignerSha256": signer,
            "androidIdCommitment": commitment,
        },
        "coordinates": coords,
        "branchName": branch_raw.decode("utf-8"),
        "protection": protection,
        "installerRevision": installer_rev,
        "delegationRevision": delegation_rev,
        "serial": serial,
    }


def parse_legacy_signing(data: bytes) -> dict[str, Any]:
    if len(data) > 65536:
        raise Refuse("REFUSE_OVERSIZE")
    r = Reader(data)
    if r.string() != PROFILE_V1:
        raise Refuse("REFUSE_PROFILE_UNSUPPORTED")
    if r.string() != DOM_V1["signing_body"]:
        raise Refuse("REFUSE_DOMAIN")
    if r.int() != ROLE_V1:
        raise Refuse("REFUSE_ROLE")
    body = r.field()
    if not body:
        raise Refuse("REFUSE_BODY_EMPTY")
    if len(body) > 65024:
        raise Refuse("REFUSE_OVERSIZE")
    r.finish()
    return parse_legacy_record(body)


def parse_legacy_envelope(data: bytes) -> dict[str, Any]:
    if len(data) > 65536:
        raise Refuse("REFUSE_OVERSIZE")
    r = Reader(data)
    if r.string() != PROFILE_V1:
        raise Refuse("REFUSE_PROFILE_UNSUPPORTED")
    if r.string() != DOM_V1["signed_document"]:
        raise Refuse("REFUSE_DOMAIN")
    if r.int() != ROLE_V1:
        raise Refuse("REFUSE_ROLE")
    body = r.field()
    if not body:
        raise Refuse("REFUSE_BODY_EMPTY")
    if len(body) > 65024:
        raise Refuse("REFUSE_OVERSIZE")
    sig = r.field()
    if len(sig) != 64:
        raise Refuse("REFUSE_SIGNATURE_SHAPE")
    r.finish()
    return parse_legacy_record(body)


def parse_v2_target(data: bytes) -> dict[str, Any]:
    if len(data) > 8192:
        raise Refuse("REFUSE_OVERSIZE")
    r = Reader(data)
    if r.string() != PROFILE_V2:
        raise Refuse("REFUSE_PROFILE_UNSUPPORTED")
    if r.string() != DOM_V2["target"]:
        raise Refuse("REFUSE_DOMAIN")
    if r.int() != 2:
        raise Refuse("REFUSE_VERSION")
    kind = r.string()
    if kind not in V2_KINDS:
        raise Refuse("REFUSE_TARGET_KIND")
    identity: dict[str, Any] = {}
    if kind == "WINDOWS_PACKAGED_APP_V1":
        identity["packageFamilyName"] = r.string()
        identity["applicationUserModelId"] = r.string()
        if not is_pfn(identity["packageFamilyName"]) or not is_aumid(
            identity["applicationUserModelId"]
        ):
            raise Refuse("REFUSE_GRAMMAR")
        if (
            identity["applicationUserModelId"].split("!", 1)[0].lower()
            != identity["packageFamilyName"].lower()
        ):
            raise Refuse("REFUSE_GRAMMAR")
    elif kind == "WINDOWS_SERVICE_V1":
        identity["serviceSid"] = r.string()
        identity["serviceAccountSid"] = r.string()
        if not is_service_sid(identity["serviceSid"]) or not is_general_sid(
            identity["serviceAccountSid"]
        ):
            raise Refuse("REFUSE_GRAMMAR")
    elif kind == "WINDOWS_PACKAGED_SERVICE_V1":
        identity["packageFamilyName"] = r.string()
        identity["applicationUserModelId"] = r.string()
        identity["serviceSid"] = r.string()
        identity["serviceAccountSid"] = r.string()
        if not is_pfn(identity["packageFamilyName"]) or not is_aumid(
            identity["applicationUserModelId"]
        ):
            raise Refuse("REFUSE_GRAMMAR")
        if (
            identity["applicationUserModelId"].split("!", 1)[0].lower()
            != identity["packageFamilyName"].lower()
        ):
            raise Refuse("REFUSE_GRAMMAR")
        if not is_service_sid(identity["serviceSid"]) or not is_general_sid(
            identity["serviceAccountSid"]
        ):
            raise Refuse("REFUSE_GRAMMAR")
    elif kind in ("MACOS_SERVICE_V1", "MACOS_UI_V1"):
        signing_raw = r.string_bytes()
        check_signing_identifier(signing_raw)
        identity["signingIdentifier"] = signing_raw.decode("utf-8")
        identity["teamIdentifier"] = r.string()
        identity["designatedRequirementSha256"] = r.string()
        if not TEAM_RE.fullmatch(identity["teamIdentifier"]):
            raise Refuse("REFUSE_GRAMMAR")
        if not HEX64_RE.fullmatch(identity["designatedRequirementSha256"]):
            raise Refuse("REFUSE_GRAMMAR")
    else:
        identity["bundleIdentifier"] = r.string()
        identity["appIdGroup"] = r.string()
        if not is_bundle_id(identity["bundleIdentifier"]):
            raise Refuse("REFUSE_GRAMMAR")
        if not is_app_id_group(identity["appIdGroup"], identity["bundleIdentifier"]):
            raise Refuse("REFUSE_GRAMMAR")
    r.finish()
    return {"kind": kind, "identity": identity}


def parse_v2_prep(data: bytes) -> dict[str, Any]:
    if len(data) > 65024:
        raise Refuse("REFUSE_OVERSIZE")
    r = Reader(data)
    if r.string() != PROFILE_V2:
        raise Refuse("REFUSE_PROFILE_UNSUPPORTED")
    if r.string() != DOM_V2["preparation"]:
        raise Refuse("REFUSE_DOMAIN")
    if r.int() != 2:
        raise Refuse("REFUSE_VERSION")
    root = r.string()
    if not UUID_RE.fullmatch(root):
        raise Refuse("REFUSE_GRAMMAR")
    root_digest = r.string()
    if not HEX64_RE.fullmatch(root_digest):
        raise Refuse("REFUSE_GRAMMAR")
    issuer = r.string()
    if not UUID_RE.fullmatch(issuer):
        raise Refuse("REFUSE_GRAMMAR")
    delegation = r.string()
    if not HEX64_RE.fullmatch(delegation):
        raise Refuse("REFUSE_GRAMMAR")
    installer = r.string()
    if not UUID_RE.fullmatch(installer):
        raise Refuse("REFUSE_GRAMMAR")
    installer_rev = r.long()
    delegation_rev = r.long()
    coords = []
    for _ in range(12):
        value = r.string()
        if not UUID_RE.fullmatch(value):
            raise Refuse("REFUSE_GRAMMAR")
        coords.append(value)
    if len(set(coords)) != 12:
        raise Refuse("REFUSE_DUPLICATE_COORDINATE")
    serial = r.long()
    nonce = r.field()
    if len(nonce) != 32:
        raise Refuse("REFUSE_GRAMMAR")
    target_bytes = r.field()
    target = parse_v2_target(target_bytes)
    branch_raw = r.string_bytes()
    check_v2_label(branch_raw)
    purpose = r.string()
    if purpose != PURPOSE_V2:
        raise Refuse("REFUSE_GRAMMAR")
    r.finish()
    return {
        "target": target,
        "coordinates": coords,
        "branchName": branch_raw.decode("utf-8"),
        "installerRevision": installer_rev,
        "delegationRevision": delegation_rev,
        "serial": serial,
    }


def parse_v2_signing(data: bytes) -> dict[str, Any]:
    if len(data) > 65536:
        raise Refuse("REFUSE_OVERSIZE")
    r = Reader(data)
    if r.string() != PROFILE_V2:
        raise Refuse("REFUSE_PROFILE_UNSUPPORTED")
    if r.string() != DOM_V2["signing_body"]:
        raise Refuse("REFUSE_DOMAIN")
    tag = r.string()
    if tag != ROLE_V2:
        raise Refuse("REFUSE_ROLE")
    body = r.field()
    if not body:
        raise Refuse("REFUSE_BODY_EMPTY")
    if len(body) > 65024:
        raise Refuse("REFUSE_OVERSIZE")
    r.finish()
    return parse_v2_prep(body)


def parse_v2_envelope(data: bytes) -> dict[str, Any]:
    if len(data) > 65536:
        raise Refuse("REFUSE_OVERSIZE")
    r = Reader(data)
    if r.string() != PROFILE_V2:
        raise Refuse("REFUSE_PROFILE_UNSUPPORTED")
    if r.string() != DOM_V2["signed_document"]:
        raise Refuse("REFUSE_DOMAIN")
    tag = r.string()
    if tag != ROLE_V2:
        raise Refuse("REFUSE_ROLE")
    body = r.field()
    if not body:
        raise Refuse("REFUSE_BODY_EMPTY")
    if len(body) > 65024:
        raise Refuse("REFUSE_OVERSIZE")
    sig = r.field()
    if len(sig) != 64:
        raise Refuse("REFUSE_SIGNATURE_SHAPE")
    r.finish()
    return parse_v2_prep(body)


# ---------------------------------------------------------------------------
# Consumer / factory / iOS decision oracles
# ---------------------------------------------------------------------------


def run_consumer(consumer: str, data: bytes) -> str:
    try:
        if consumer == "LEGACY_TARGET_MATCHER":
            parse_legacy_target(data)
        elif consumer == "LEGACY_PREPARATION_PARSER":
            parse_legacy_record(data)
        elif consumer == "V2_TARGET_PARSER":
            parse_v2_target(data)
        elif consumer == "V2_PREPARATION_PARSER":
            parse_v2_prep(data)
        else:
            raise ValueError(consumer)
        return "ACCEPT_CONSUMER"
    except Refuse as exc:
        return exc.code


def factory_route(kind: str, factory: str) -> tuple[str, str]:
    """Return (discrimination, policy_gate) for a parsed target kind."""
    if kind == "IOS_APP_CONTEXT_V1" and factory == "IOS_ACTIVE_APP":
        return "REFUSE_NON_EXCLUSIVE_CONTEXT", "NONE"
    if factory == "IOS_EXTENSION_APP":
        if kind == "IOS_ACTIVE_APP_V1":
            return "REFUSE_NATIVE_OBSERVATION_UNAVAILABLE", "NONE"
        return "REFUSE_TARGET_KIND", "NONE"
    if factory == "V2_IDENTITY":
        if kind in V2_KINDS:
            return "MATCH_TARGET_KIND", "NONE"
        return "REFUSE_TARGET_KIND", "NONE"
    if factory not in V2_FACTORIES:
        raise ValueError(factory)
    if kind not in V2_KINDS:
        return "REFUSE_TARGET_KIND", "NONE"

    kind_platform = (
        "WINDOWS"
        if kind.startswith("WINDOWS_")
        else "MACOS"
        if kind.startswith("MACOS_")
        else "IOS"
    )
    factory_platform = (
        "WINDOWS"
        if factory.startswith("WINDOWS_")
        else "MACOS"
        if factory.startswith("MACOS_")
        else "IOS"
    )
    if kind_platform != factory_platform:
        return "REFUSE_PLATFORM_MISMATCH", "NONE"

    if factory == "WINDOWS_UI":
        if kind == "WINDOWS_PACKAGED_APP_V1":
            return "MATCH_TARGET_KIND", "NONE"
        return "REFUSE_ROLE_MISMATCH", "NONE"
    if factory == "WINDOWS_SERVICE":
        if kind == "WINDOWS_SERVICE_V1":
            return "MATCH_TARGET_KIND", "NONE"
        if kind == "WINDOWS_PACKAGED_SERVICE_V1":
            return "REFUSE_TARGET_KIND", "NONE"
        return "REFUSE_ROLE_MISMATCH", "NONE"
    if factory == "WINDOWS_PACKAGED_SERVICE":
        if kind == "WINDOWS_PACKAGED_SERVICE_V1":
            return "MATCH_TARGET_KIND", "NONE"
        if kind == "WINDOWS_SERVICE_V1":
            return "REFUSE_TARGET_KIND", "NONE"
        return "REFUSE_ROLE_MISMATCH", "NONE"
    if factory == "MACOS_UI":
        if kind == "MACOS_UI_V1":
            return "MATCH_TARGET_KIND", "NONE"
        return "REFUSE_ROLE_MISMATCH", "NONE"
    if factory == "MACOS_SERVICE":
        if kind == "MACOS_SERVICE_V1":
            return "MATCH_TARGET_KIND", "NONE"
        return "REFUSE_ROLE_MISMATCH", "NONE"
    if factory == "IOS_ACTIVE_APP":
        if kind == "IOS_ACTIVE_APP_V1":
            return "MATCH_TARGET_KIND", "REFUSE_POLICY_PENDING"
        return "REFUSE_PLATFORM_MISMATCH", "NONE"
    raise ValueError(factory)


def ios_decision(target: dict[str, Any], observation: dict[str, Any]) -> str:
    """Conditional iOS policy oracle.  It cannot grant native acceptance."""
    if observation["context"] != "ACTIVE_FULL_APP":
        return observation.get("context_expected", "REFUSE_NATIVE_OBSERVATION_UNAVAILABLE")
    observed_bundle = observation.get("observed_bundle")
    if observed_bundle is None or observed_bundle == "UNAVAILABLE":
        return "REFUSE_NATIVE_OBSERVATION_UNAVAILABLE"
    if observed_bundle.lower() != target["bundleIdentifier"].lower():
        return "REFUSE_IDENTITY_MISMATCH"
    group = observation.get("group")
    if group in (None, "OMITTED", "ERR_SEC_ITEM_NOT_FOUND"):
        return "REFUSE_NATIVE_OBSERVATION_UNAVAILABLE"
    if group == "ERR_SEC_MISSING_ENTITLEMENT":
        return "REFUSE_KEYCHAIN_AUTHORIZATION_UNRESOLVED"
    if group != target["appIdGroup"]:
        return "REFUSE_KEYCHAIN_SCOPE"
    marker = observation.get("marker")
    if marker == "ERR_SEC_ITEM_NOT_FOUND":
        return "REFUSE_NATIVE_OBSERVATION_UNAVAILABLE"
    if marker == "ERR_SEC_MISSING_ENTITLEMENT":
        return "REFUSE_KEYCHAIN_AUTHORIZATION_UNRESOLVED"
    if marker != "PRESENT_EXACT":
        return "REFUSE_KEYCHAIN_SCOPE"
    if observation.get("key_proof") != "PRESENT":
        return "REFUSE_UNRESOLVED"
    if observation.get("p1") == "PENDING":
        return "REFUSE_POLICY_PENDING"
    raise ValueError("P1 must remain PENDING in this packet")


# ---------------------------------------------------------------------------
# Checks
# ---------------------------------------------------------------------------


class Checker:
    def __init__(self) -> None:
        self.failures: list[str] = []

    def check(self, condition: bool, message: str) -> None:
        if not condition:
            self.failures.append(message)

    def eq(self, actual: Any, expected: Any, message: str) -> None:
        self.check(actual == expected, f"{message}: expected {expected!r}, got {actual!r}")

    def build(self, entry: dict[str, Any], data: dict[str, Any]) -> bytes:
        builder = entry["builder"]
        profile = data["profiles"]
        if builder == "legacy_target":
            return build_legacy_target(profile["legacy"]["target"])
        if builder == "legacy_body":
            return build_legacy_body(profile["legacy"])
        if builder == "legacy_record":
            return build_legacy_record(profile["legacy"])
        if builder == "legacy_signing":
            return build_legacy_signing(profile["legacy"])
        if builder == "legacy_envelope":
            return build_legacy_envelope(profile["legacy"])
        if builder == "v2_target":
            return build_v2_target(entry["kind"], entry["identity"])
        if builder == "v2_prep":
            return build_v2_record(profile["v2"], entry["kind"], entry["identity"])
        if builder == "v2_signed_body":
            record = build_v2_record(profile["v2"], entry["kind"], entry["identity"])
            return build_v2_signing(profile["v2"], record)
        if builder == "v2_signed_envelope":
            record = build_v2_record(profile["v2"], entry["kind"], entry["identity"])
            return build_v2_envelope(profile["v2"], record)
        raise ValueError(builder)

    def expect(self, fn, expected: str, label: str) -> None:
        try:
            fn()
            actual = "ACCEPT"
        except Refuse as exc:
            actual = exc.code
        self.eq(actual, expected, label)


def load_json(path: str) -> dict[str, Any]:
    with open(path, "r", encoding="utf-8") as handle:
        return json.load(handle)


def check_contract_shape(checker: Checker, data: dict[str, Any]) -> None:
    checker.eq(data["profile_ids"]["v1"], PROFILE_V1, "v1 profile")
    checker.eq(data["profile_ids"]["v2"], PROFILE_V2, "v2 profile")
    checker.eq(data["domains"]["v1"], DOM_V1, "v1 domains")
    checker.eq(data["domains"]["v2"], DOM_V2, "v2 domains")
    checker.eq(data["role"]["v1"], ROLE_V1, "v1 role")
    checker.eq(data["role"]["v2"], ROLE_V2, "v2 role")
    declared = data["trim_whitespace_set_codepoints"]
    checker.eq(len(declared), len(set(declared)), "trim set unique")
    checker.eq(sorted(declared), sorted(TRIM_SET), "trim set exact 28 literals")
    checker.eq(data["status"], "FROZEN_ERRATUM_DESIGN_NOT_RUN", "design status")
    checker.eq(data["runtime_status"], "NOT_RUN", "runtime status")
    checker.eq(data["policy_status"], "P1_PENDING", "P1 status")
    legacy = data["legacy_label_contract"]
    checker.eq(legacy["profile"], PROFILE_V1, "legacy label profile")
    checker.eq(legacy["domain"], DOM_V1["preparation"], "legacy label domain")
    checker.eq(legacy["byte_cap"], 640, "legacy label byte cap")
    checker.eq((legacy["utf16_unit_min"], legacy["utf16_unit_max"]), (1, 160), "legacy UTF-16 bounds")
    checker.eq(sorted(legacy["trim_set_codepoints"]), sorted(TRIM_SET), "legacy contract trim set")
    checker.eq(legacy["precedence"][0], "BYTE_CAP>REFUSE_OVERSIZE", "legacy precedence first")
    checker.eq(legacy["precedence"][-1], "ACCEPT", "legacy precedence last")
    v2_label = data["v2_label_contract"]
    checker.eq((v2_label["byte_min"], v2_label["byte_max"]), (1, 640), "V2 label bounds")
    checker.eq(v2_label["forbidden_categories"], ["Cc", "Cf"], "V2 label categories")
    checker.eq(v2_label["trim_rule"], "NONE", "V2 label has no trim rule")
    mac_sign = data["macos_signing_identifier_contract"]
    checker.eq((mac_sign["byte_min"], mac_sign["byte_max"]), (1, 255), "macOS identifier bounds")
    checker.eq(mac_sign["forbidden_categories"], ["Cc", "Cf"], "macOS identifier categories")
    checker.eq(mac_sign["forbidden_literals"], ['"', "\\"], "macOS identifier literals")
    role_tag = data["role_tag_contract"]
    checker.eq(role_tag["exact"], ROLE_V2, "role tag exact")
    checker.eq((role_tag["byte_min"], role_tag["byte_max"]), (1, 64), "role tag bounds")
    checker.eq(data["ios_order"], [
        "ACTIVE_FULL_APP_CONTEXT",
        "BUNDLE_OBSERVATION",
        "BUNDLE_CASE_INSENSITIVE_COMPARE",
        "EXPLICIT_GROUP_MARKER_READ",
        "SEPARATE_KEY_PROOF",
        "P1_POLICY_GATE",
    ], "iOS decision order")
    no_authority = data["no_authority"]
    checker.eq(no_authority["grants"], [], "no DATA grants")
    required_prohibitions = {
        "native_key_open",
        "keychain_create",
        "file_open",
        "namespace_mutation",
        "service_token_acquire",
        "master_authority",
        "employee_identity",
        "device_admission",
        "sdk_peer_identity",
        "room_authority",
    }
    checker.eq(
        set(no_authority["prohibited_effects"]),
        required_prohibitions,
        "no-authority prohibited effects",
    )
    checker.check(
        all(value == 0 for value in no_authority["refusal_side_effects"].values()),
        "refusal side effects all zero",
    )
    checker.check(
        "DATA" in no_authority["observation_limit"]
        and "NOT_RUN" in no_authority["observation_limit"],
        "observation limit is behaviour-level and NOT_RUN",
    )
    separate = data["separate_contracts"]["signing_mutation_erratum"]
    checker.eq(separate["read"], False, "signing-mutation erratum not read")
    checker.eq(separate["modified"], False, "signing-mutation erratum not modified")
    checker.eq(separate["depended_on"], False, "signing-mutation erratum not depended on")


def check_canonical(checker: Checker, data: dict[str, Any]) -> None:
    entries = data["canonical42"]
    checker.eq(len(entries), 42, "canonical42 count")
    ids = [entry["id"] for entry in entries]
    checker.eq(len(ids), len(set(ids)), "canonical42 unique IDs")
    for entry in entries:
        built = checker.build(entry, data)
        checker.eq(len(built), entry["length"], f"{entry['id']} length")
        checker.eq(sha256_hex(built), entry["sha256"], f"{entry['id']} sha256")
        if entry["builder"].startswith("legacy"):
            if entry["builder"] == "legacy_target":
                parse_legacy_target(built)
            elif entry["builder"] == "legacy_body":
                pass
            elif entry["builder"] == "legacy_record":
                parse_legacy_record(built)
            elif entry["builder"] == "legacy_signing":
                parse_legacy_signing(built)
            elif entry["builder"] == "legacy_envelope":
                parse_legacy_envelope(built)
        elif entry["builder"] == "v2_target":
            parse_v2_target(built)
        elif entry["builder"] == "v2_prep":
            parse_v2_prep(built)
        elif entry["builder"] == "v2_signed_body":
            parse_v2_signing(built)
        elif entry["builder"] == "v2_signed_envelope":
            parse_v2_envelope(built)


def check_legacy_labels(checker: Checker, data: dict[str, Any]) -> None:
    profile = data["profiles"]["legacy"]
    entries = data["legacy_label_vectors"]
    ids = [entry["id"] for entry in entries]
    checker.eq(len(ids), len(set(ids)), "legacy label vector IDs unique")
    for entry in entries:
        raw = bytes.fromhex(entry["label_utf8_hex"])
        record = build_legacy_record(profile, raw)
        checker.eq(len(record), entry["record_length"], f"{entry['id']} record length")
        checker.eq(sha256_hex(record), entry["record_sha256"], f"{entry['id']} record sha256")
        expected = entry["expected"]
        lab = "label"
        if expected == "ACCEPT":
            checkpoint = build_legacy_record(profile, raw)
            try:
                check_legacy_label(raw)
                parse_legacy_record(checkpoint)
                actual = "ACCEPT"
            except Refuse as exc:
                actual = exc.code
        else:
            try:
                parse_legacy_record(record)
                actual = "ACCEPT"
            except Refuse as exc:
                actual = exc.code
        checker.eq(actual, expected, f"{entry['id']} outcome")
        if entry.get("tested_utf16_units") is not None:
            checker.eq(utf16_units(raw.decode("utf-8")), entry["tested_utf16_units"], f"{entry['id']} units")
        checker.eq(len(raw), entry["label_bytes"], f"{entry['id']} label bytes")


def check_v2_labels(checker: Checker, data: dict[str, Any]) -> None:
    profile = data["profiles"]["v2"]
    kind = "WINDOWS_PACKAGED_APP_V1"
    identity = data["canonical_by_kind"][kind]
    entries = data["v2_branch_vectors"]
    ids = [entry["id"] for entry in entries]
    checker.eq(len(ids), len(set(ids)), "v2 branch vector IDs unique")
    for entry in entries:
        raw = bytes.fromhex(entry["label_utf8_hex"])
        record = build_v2_record(profile, kind, identity, branch_raw=raw)
        checker.eq(len(record), entry["record_length"], f"{entry['id']} record length")
        checker.eq(sha256_hex(record), entry["record_sha256"], f"{entry['id']} record sha256")
        expected = entry["expected"]
        try:
            parse_v2_prep(record)
            actual = "ACCEPT"
        except Refuse as exc:
            actual = exc.code
        checker.eq(actual, expected, f"{entry['id']} outcome")
        checker.eq(len(raw), entry["label_bytes"], f"{entry['id']} label bytes")


def check_signing_identifiers(checker: Checker, data: dict[str, Any]) -> None:
    profile = data["profiles"]["v2"]
    kind = "MACOS_SERVICE_V1"
    identity = data["canonical_by_kind"][kind]
    entries = data["macos_signing_vectors"]
    ids = [entry["id"] for entry in entries]
    checker.eq(len(ids), len(set(ids)), "macOS signing vector IDs unique")
    for entry in entries:
        raw = bytes.fromhex(entry["value_utf8_hex"])
        checker.eq(len(raw), entry["value_bytes"], f"{entry['id']} value bytes")
        target = build_v2_target(kind, identity, signing_raw=raw)
        checker.eq(len(target), entry["target_length"], f"{entry['id']} target length")
        checker.eq(sha256_hex(target), entry["target_sha256"], f"{entry['id']} target sha256")
        try:
            parse_v2_target(target)
            actual = "ACCEPT"
        except Refuse as exc:
            actual = exc.code
        checker.eq(actual, entry["expected"], f"{entry['id']} outcome")


def check_utf8(checker: Checker, data: dict[str, Any]) -> None:
    profile = data["profiles"]
    for entry in data["utf8_vectors"]:
        field = entry["field"]
        raw = bytes.fromhex(entry["value_utf8_hex"])
        if field == "legacy_branch":
            payload = build_legacy_record(profile["legacy"], raw)
            try:
                parse_legacy_record(payload)
                actual = "ACCEPT"
            except Refuse as exc:
                actual = exc.code
        elif field == "v2_branch":
            identity = data["canonical_by_kind"]["WINDOWS_PACKAGED_APP_V1"]
            payload = build_v2_record(
                profile["v2"], "WINDOWS_PACKAGED_APP_V1", identity, branch_raw=raw
            )
            try:
                parse_v2_prep(payload)
                actual = "ACCEPT"
            except Refuse as exc:
                actual = exc.code
        elif field == "macos_signing_identifier":
            identity = data["canonical_by_kind"]["MACOS_SERVICE_V1"]
            payload = build_v2_target(
                "MACOS_SERVICE_V1", identity, signing_raw=raw
            )
            try:
                parse_v2_target(payload)
                actual = "ACCEPT"
            except Refuse as exc:
                actual = exc.code
        else:
            raise ValueError(field)
        checker.eq(actual, entry["expected"], f"{entry['id']} outcome")
        checker.eq(
            sha256_hex(payload), entry["payload_sha256"], f"{entry['id']} payload sha256"
        )
        checker.eq(len(payload), entry["payload_length"], f"{entry['id']} payload length")


def check_role_tags(checker: Checker, data: dict[str, Any]) -> None:
    profile = data["profiles"]["v2"]
    kind = "WINDOWS_PACKAGED_APP_V1"
    identity = data["canonical_by_kind"][kind]
    record = build_v2_record(profile, kind, identity)
    for entry in data["role_tag_vectors"]:
        raw = bytes.fromhex(entry["tag_utf8_hex"])
        checker.eq(len(raw), entry["tag_bytes"], f"{entry['id']} tag bytes")
        if entry["layer"] == "signed_body":
            payload = build_v2_signing(profile, record, role_tag_raw=raw)
            parser = parse_v2_signing
        elif entry["layer"] == "signed_envelope":
            payload = build_v2_envelope(profile, record, role_tag_raw=raw)
            parser = parse_v2_envelope
        else:
            raise ValueError(entry["layer"])
        try:
            parser(payload)
            actual = "ACCEPT"
        except Refuse as exc:
            actual = exc.code
        checker.eq(actual, entry["expected"], f"{entry['id']} outcome")
        checker.eq(
            sha256_hex(payload), entry["payload_sha256"], f"{entry['id']} payload sha256"
        )
        checker.eq(len(payload), entry["payload_length"], f"{entry['id']} payload length")


def check_legacy_caps(checker: Checker, data: dict[str, Any]) -> None:
    profile = data["profiles"]["legacy"]
    base = build_legacy_record(profile)
    for entry in data["legacy_cap_vectors"]:
        target_len = entry["record_length"]
        if target_len < len(base):
            raise ValueError("cap record shorter than base")
        payload = base + b"\x00" * (target_len - len(base))
        checker.eq(len(payload), target_len, f"{entry['id']} length")
        checker.eq(sha256_hex(payload), entry["record_sha256"], f"{entry['id']} sha256")
        try:
            parse_legacy_record(payload)
            actual = "ACCEPT"
        except Refuse as exc:
            actual = exc.code
        checker.eq(actual, entry["expected"], f"{entry['id']} outcome")


def check_factory_matrix(checker: Checker, data: dict[str, Any]) -> None:
    matrix = data["factory_matrix"]
    cells = matrix["cells"]
    checker.eq(len(cells), len(matrix["factories"]) * len(matrix["targets"]), "factory cell count")
    seen = set()
    for cell in cells:
        key = (cell["target"], cell["factory"])
        checker.check(key not in seen, f"duplicate factory cell {key}")
        seen.add(key)
        target_bytes = build_v2_target(
            cell["target"], data["canonical_by_kind"][cell["target"]]
        )
        parsed_kind = parse_v2_target(target_bytes)["kind"]
        expected = (cell["discrimination"], cell["policy_gate"])
        actual = factory_route(parsed_kind, cell["factory"])
        checker.eq(actual, expected, f"factory {key}")
    for cell in data["special_factory_cells"]:
        expected = (cell["discrimination"], cell["policy_gate"])
        if cell["target"] in V2_KINDS:
            target_bytes = build_v2_target(
                cell["target"], data["canonical_by_kind"][cell["target"]]
            )
            parsed_kind = parse_v2_target(target_bytes)["kind"]
        else:
            parsed_kind = cell["target"]
        actual = factory_route(parsed_kind, cell["factory"])
        checker.eq(actual, expected, f"special factory {cell['target']}->{cell['factory']}")
    for entry in data["unsupported_targets"]:
        if entry["factory"] == "V2_TARGET_PARSER":
            # A target-kind string is only visible after profile/domain/version.
            payload = frame(
                PROFILE_V2,
                DOM_V2["target"],
                i32(2) + s(bytes.fromhex(entry["kind_utf8_hex"])) + b"",
            )
            try:
                parse_v2_target(payload)
                actual = "ACCEPT"
            except Refuse as exc:
                actual = exc.code
            checker.eq(actual, entry["expected"], f"unsupported {entry['id']}")
        else:
            checker.eq(
                factory_route(entry["kind"], entry["factory"])[0],
                entry["expected"],
                f"unsupported {entry['id']}",
            )


def check_cross_version(checker: Checker, data: dict[str, Any]) -> None:
    profile = data["profiles"]
    v1_target = build_legacy_target(profile["legacy"]["target"])
    v1_record = build_legacy_record(profile["legacy"])
    v2_kind = "WINDOWS_PACKAGED_APP_V1"
    v2_identity = data["canonical_by_kind"][v2_kind]
    v2_target = build_v2_target(v2_kind, v2_identity)
    v2_record = build_v2_record(profile["v2"], v2_kind, v2_identity)
    blobs = {
        "V1_TARGET": v1_target,
        "V1_PREPARATION": v1_record,
        "V2_TARGET": v2_target,
        "V2_PREPARATION": v2_record,
    }
    for entry in data["cross_version"]:
        actual = run_consumer(entry["consumer"], blobs[entry["presentation"]])
        checker.eq(actual, entry["expected"], f"cross-version {entry['id']}")


def check_ios(checker: Checker, data: dict[str, Any]) -> None:
    kind = "IOS_ACTIVE_APP_V1"
    target = data["canonical_by_kind"][kind]
    checker.eq(data["p1"]["status"], "PENDING_LEAD_OWNER_CONFIRMATION", "P1 pending")
    for entry in data["ios_oracles"]:
        actual = ios_decision(target, entry["observation"])
        checker.eq(actual, entry["expected"], f"iOS oracle {entry['id']}")
        if actual.startswith("ACCEPT"):
            checker.check(False, f"iOS oracle {entry['id']} must not accept while P1 is pending")
    for entry in data["native_observations"]:
        checker.eq(entry["current_result"], "NOT_RUN", f"native {entry['id']} NOT_RUN")
        checker.eq(entry["representation"], "NATIVE_ONLY_NOT_DATA", f"native {entry['id']} representation")
        checker.check(bool(entry["binding"]), f"native {entry['id']} binding")


def check_preserved(checker: Checker, data: dict[str, Any], manifest: dict[str, Any]) -> None:
    preserved = manifest["preserved_v3"]
    checker.eq(len(preserved), 12, "v3 preserved file count")
    expected_manifest = "d0ca056f7104892a6b9ed47e76aab2c7d8adfda85e936785f2b45869d9a7c7d4"
    found = [entry for entry in preserved if entry["path"] == "manifest.json"]
    checker.eq(len(found), 1, "v3 manifest pin present")
    if found:
        checker.eq(found[0]["sha256"], expected_manifest, "v3 manifest sha256")
    checker.eq(manifest["preserved_manifest_sha256"], expected_manifest, "manifest preserved hash")
    checker.eq(
        manifest["canonical42_count"],
        len(data["canonical42"]),
        "manifest canonical42 count",
    )
    checker.eq(manifest["counts"]["cases"], data["counts"]["cases"], "manifest case count")
    checker.eq(
        manifest["counts"]["legacy_label_vectors"],
        len(data["legacy_label_vectors"]),
        "manifest legacy label count",
    )
    checker.eq(
        manifest["counts"]["v2_branch_vectors"],
        len(data["v2_branch_vectors"]),
        "manifest v2 branch count",
    )
    checker.eq(
        manifest["counts"]["factory_cells"],
        len(data["factory_matrix"]["cells"]),
        "manifest factory count",
    )


def check_manifest_files(checker: Checker, manifest: dict[str, Any], directory: str) -> None:
    for entry in manifest["files"]:
        path = os.path.join(directory, entry["path"])
        with open(path, "rb") as handle:
            raw = handle.read()
        checker.eq(len(raw), entry["bytes"], f"manifest bytes {entry['path']}")
        checker.eq(sha256_hex(raw), entry["sha256"], f"manifest sha256 {entry['path']}")
    manifest_path = os.path.join(directory, "manifest.json")
    with open(manifest_path, "rb") as handle:
        manifest_raw = handle.read()
    manifest_hash = sha256_hex(manifest_raw)
    hash_path = os.path.join(directory, "manifest.sha256")
    with open(hash_path, "r", encoding="ascii") as handle:
        recorded = handle.read().strip().split()
    checker.eq(len(recorded), 2, "manifest.sha256 shape")
    if len(recorded) == 2:
        checker.eq(recorded[0], manifest_hash, "manifest.sha256 hash")
        checker.eq(recorded[1], "manifest.json", "manifest.sha256 filename")


def check_no_private_paths(checker: Checker, directory: str, manifest: dict[str, Any]) -> None:
    forbidden = ("/" + "root/", "/" + "home/", "C:" + "\\Users\\", "\\" + "Users\\")
    for entry in manifest["files"]:
        if entry["path"] == "validate.py":
            continue
        path = os.path.join(directory, entry["path"])
        with open(path, "r", encoding="utf-8", errors="replace") as handle:
            text = handle.read()
        for needle in forbidden:
            checker.check(needle not in text, f"private path token {needle!r} in {entry['path']}")


def check_manifest_structure(checker: Checker, manifest: dict[str, Any]) -> None:
    checker.eq(manifest["status"], "FROZEN_ERRATUM_DESIGN_NOT_RUN", "manifest status")
    checker.eq(manifest["runtime_status"], "NOT_RUN", "manifest runtime")
    checker.eq(manifest["policy_status"], "P1_PENDING", "manifest policy")
    checker.eq(manifest["design_id"], "foundation-installed-application-identity-compatibility-errata-v2", "manifest id")
    checker.eq(len(manifest["preserved_v1_v2"]), 2, "v1/v2 predecessor manifests")


def check_predecessor_files(
    checker: Checker, manifest: dict[str, Any], predecessor_root: str
) -> None:
    for entry in manifest["preserved_v3"]:
        path = os.path.join(predecessor_root, entry["path"])
        with open(path, "rb") as handle:
            raw = handle.read()
        checker.eq(len(raw), entry["bytes"], f"predecessor bytes {entry['path']}")
        checker.eq(sha256_hex(raw), entry["sha256"], f"predecessor sha256 {entry['path']}")
    for pred in manifest["preserved_v1_v2"]:
        path = os.path.join(predecessor_root, pred["manifest_path"])
        with open(path, "rb") as handle:
            raw = handle.read()
        checker.eq(sha256_hex(raw), pred["manifest_sha256"], f"predecessor {pred['version']} manifest")


def validate(directory: str, predecessor_root: str | None = None, parent_erratum_dir: str | None = None) -> dict[str, Any]:
    data = load_json(os.path.join(directory, "vectors.json"))
    manifest = load_json(os.path.join(directory, "manifest.json"))
    checker = Checker()
    check_contract_shape(checker, data)
    check_manifest_structure(checker, manifest)
    check_canonical(checker, data)
    check_legacy_labels(checker, data)
    check_v2_labels(checker, data)
    check_signing_identifiers(checker, data)
    check_utf8(checker, data)
    check_role_tags(checker, data)
    check_legacy_caps(checker, data)
    check_factory_matrix(checker, data)
    check_cross_version(checker, data)
    check_ios(checker, data)
    check_preserved(checker, data, manifest)
    check_manifest_files(checker, manifest, directory)
    check_no_private_paths(checker, directory, manifest)
    if predecessor_root:
        check_predecessor_files(checker, manifest, predecessor_root)
    if parent_erratum_dir:
        parent = load_json(os.path.join(directory, "parent-pins.json"))
        checker.eq(parent["parent_design_id"], "foundation-installed-application-identity-compatibility-errata-v1", "v1 parent design")
        with open(os.path.join(parent_erratum_dir, "manifest.json"), "rb") as handle:
            checker.eq(sha256_hex(handle.read()), parent["parent_manifest_sha256"], "v1 parent manifest")
        checker.eq(len(parent["files"]), 8, "v1 eight pins")
        checker.eq({f["path"] for f in parent["files"]}, {name for name in os.listdir(parent_erratum_dir) if os.path.isfile(os.path.join(parent_erratum_dir, name))}, "v1 exact file set")
        for entry in parent["files"]:
            with open(os.path.join(parent_erratum_dir, entry["path"]), "rb") as handle:
                raw = handle.read()
            checker.eq(len(raw), entry["bytes"], "v1 parent bytes " + entry["path"])
            checker.eq(sha256_hex(raw), entry["sha256"], "v1 parent hash " + entry["path"])
        previous = load_json(os.path.join(parent_erratum_dir, "vectors.json"))
        metadata = {"design_id", "version", "schema_version"}
        checker.eq({k:v for k,v in data.items() if k not in metadata}, {k:v for k,v in previous.items() if k not in metadata}, "v1 all vector content unchanged")
    checker.eq(data["design_id"], "foundation-installed-application-identity-compatibility-errata-v2", "v2 vector design")
    checker.eq(data["version"], 2, "v2 vector version")
    checker.eq(data["schema_version"], 2, "v2 vector schema")
    checker.eq({f["path"] for f in manifest["files"]}, {"README.md", "ERRATUM.md", "CASES.md", "vectors.json", "validate.py", "STATIC-CHECKS.md", "parent-pins.json"}, "complete v2 content manifest")
    return {
        "failures": checker.failures,
        "counts": data["counts"],
        "unidata_version": unicodedata.unidata_version,
    }


def print_result(result: dict[str, Any]) -> None:
    counts = result["counts"]
    if result["failures"]:
        print("FAIL: E3-008 compatibility erratum static validation")
        for failure in result["failures"]:
            print(f"  - {failure}")
        raise SystemExit(1)
    print("PASS: E3-008 compatibility erratum static validation")
    print(f"  unicode database: {result['unidata_version']}")
    print(f"  canonical42: {counts['canonical42']}")
    print(f"  legacy label vectors: {counts['legacy_label_vectors']}")
    print(f"  V2 branch vectors: {counts['v2_branch_vectors']}")
    print(f"  macOS signing vectors: {counts['macos_signing_vectors']}")
    print(f"  UTF-8 vectors: {counts['utf8_vectors']}")
    print(f"  role-tag vectors: {counts['role_tag_vectors']}")
    print(f"  legacy cap vectors: {counts['legacy_cap_vectors']}")
    print(f"  factory cells: {counts['factory_cells']} (+ special/unsupported)")
    print(f"  cross-version oracles: {counts['cross_version']}")
    print(f"  iOS oracles: {counts['ios_oracles']}")
    print(f"  native observation bindings: {counts['native_observations']} (all NOT_RUN)")
    print(f"  cases: {counts['cases']} (all NOT_RUN)")
    print("  signature/native/trust verification: NOT RUN")


# ---------------------------------------------------------------------------
# Negative controls: prove the validator is sensitive to the frozen data.
# ---------------------------------------------------------------------------


def mutate_copy(data: dict[str, Any], mutator) -> dict[str, Any]:
    clone = json.loads(json.dumps(data))
    mutator(clone)
    return clone


def expect_failure(directory: str, data: dict[str, Any], mutator, label: str) -> bool:
    clone = mutate_copy(data, mutator)
    checker = Checker()
    # Re-run the data checks only; manifest checks are deliberately excluded
    # because the in-memory candidate is not written to disk.
    try:
        check_contract_shape(checker, clone)
        check_canonical(checker, clone)
        check_legacy_labels(checker, clone)
        check_v2_labels(checker, clone)
        check_signing_identifiers(checker, clone)
        check_utf8(checker, clone)
        check_role_tags(checker, clone)
        check_legacy_caps(checker, clone)
        check_factory_matrix(checker, clone)
        check_cross_version(checker, clone)
        check_ios(checker, clone)
    except (KeyError, IndexError, ValueError, Refuse):
        return True
    return bool(checker.failures)


def run_negative_controls(directory: str) -> None:
    data = load_json(os.path.join(directory, "vectors.json"))
    controls = [
        (
            "canonical hash",
            lambda d: d["canonical42"][0].__setitem__("sha256", "0" * 64),
        ),
        (
            "legacy expected code",
            lambda d: d["legacy_label_vectors"][-1].__setitem__("expected", "ACCEPT"),
        ),
        (
            "v2 branch expected code",
            lambda d: d["v2_branch_vectors"][0].__setitem__("expected", "REFUSE_GRAMMAR"),
        ),
        (
            "signing expected code",
            lambda d: d["macos_signing_vectors"][0].__setitem__("expected", "REFUSE_GRAMMAR"),
        ),
        (
            "role tag expected code",
            lambda d: d["role_tag_vectors"][0].__setitem__("expected", "ACCEPT"),
        ),
        (
            "legacy cap expected code",
            lambda d: d["legacy_cap_vectors"][0].__setitem__("expected", "REFUSE_GRAMMAR"),
        ),
        (
            "factory cell",
            lambda d: d["factory_matrix"]["cells"][0].__setitem__("discrimination", "REFUSE_TARGET_KIND"),
        ),
        (
            "cross-version cell",
            lambda d: d["cross_version"][0].__setitem__("expected", "ACCEPT_CONSUMER"),
        ),
        (
            "iOS P1 status",
            lambda d: d["p1"].__setitem__("status", "YES"),
        ),
        (
            "runtime status",
            lambda d: d.__setitem__("runtime_status", "PASS"),
        ),
        (
            "trim set",
            lambda d: d["trim_whitespace_set_codepoints"].append(0x0085),
        ),
        (
            "no-authority grant",
            lambda d: d["no_authority"]["grants"].append("master_authority"),
        ),
    ]
    passed = 0
    for label, mutator in controls:
        if expect_failure(directory, data, mutator, label):
            passed += 1
        else:
            print(f"  NEGATIVE CONTROL FAILED: {label}")
    print(f"NEGATIVE_CONTROLS: {passed}/{len(controls)} rejected")
    if passed != len(controls):
        raise SystemExit(1)


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--directory", default=os.path.dirname(os.path.abspath(__file__)))
    parser.add_argument("--predecessor-root", default=None)
    parser.add_argument("--parent-erratum-dir", required=True)
    parser.add_argument("--negative-controls", action="store_true")
    args = parser.parse_args()
    result = validate(args.directory, args.predecessor_root, args.parent_erratum_dir)
    print_result(result)
    if args.negative_controls:
        run_negative_controls(args.directory)
    return 0


if __name__ == "__main__":
    sys.exit(main())
