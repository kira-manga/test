#!/usr/bin/env python3
"""Independent static reconstruction/validation for E3-008 identity v3.

No production imports, no native execution, no network. This checks only frozen
DATA/bytes, grammar, counts, IDs, references and SHA-256. It does not verify
signatures, native context, installed apps, Keychain behavior, service identity,
code-signing trust or authority. A static pass is not runtime or contract
acceptance.
"""
from __future__ import annotations

import hashlib
import json
import re
import struct
import sys
import unicodedata
from pathlib import Path

ROOT = Path(__file__).resolve().parent
VECTORS = json.loads((ROOT / "vectors.json").read_text())
FIXTURES = json.loads((ROOT / "fixtures.json").read_text()) if (ROOT / "fixtures.json").exists() else None
CASES_TEXT = (ROOT / "cases.md").read_text() if (ROOT / "cases.md").exists() else ""
MANIFEST = json.loads((ROOT / "manifest.json").read_text()) if (ROOT / "manifest.json").exists() else None
MANIFEST_HASH = (ROOT / "manifest.sha256").read_text().strip() if (ROOT / "manifest.sha256").exists() else ""
README = (ROOT / "README.md").read_text() if (ROOT / "README.md").exists() else ""
CONTRACT = (ROOT / "CONTRACT.md").read_text() if (ROOT / "CONTRACT.md").exists() else ""
TRUST = (ROOT / "PLATFORM-TRUST.md").read_text() if (ROOT / "PLATFORM-TRUST.md").exists() else ""
IOS_ADJ = (ROOT / "IOS-ADJUDICATION.md").read_text() if (ROOT / "IOS-ADJUDICATION.md").exists() else ""
P1_TEXT = (ROOT / "P1-DECISION-RECORD.md").read_text() if (ROOT / "P1-DECISION-RECORD.md").exists() else ""

PROFILE_V1 = "ukkera.installation/self-owned-local-p256/v1"
PROFILE_V2 = "ukkera.installation/self-owned-local-p256/v2"
DOM_V1 = {"preparation": "native-preparation/v1", "signing_body": "signed-body/v1", "signed_document": "signed-document/v1"}
DOM_V2 = {"target": "native-target/v2", "preparation": "native-preparation/v2", "signing_body": "signed-body/v2", "signed_document": "signed-document/v2"}
ROLE_V1 = 3
ROLE_V2 = "INSTALLED_NATIVE_IDENTITY_PREPARATION_V2"
KINDS = [
    "WINDOWS_PACKAGED_APP_V1",
    "WINDOWS_SERVICE_V1",
    "WINDOWS_PACKAGED_SERVICE_V1",
    "MACOS_SERVICE_V1",
    "MACOS_UI_V1",
    "IOS_ACTIVE_APP_V1",
]
V2_KINDS = set(KINDS)
COORD_ORDER = [
    "allocationId", "organizationId", "companyId", "branchId",
    "installationId", "assignmentId", "deviceId", "storageInstanceId",
    "storageKeyId", "pepperKeyId", "targetSigningKeyId", "firstActorId",
]
IOS_OBSERVATION_OUTCOMES = {
    "ACCEPT_IOS_IDENTITY", "REFUSE_POLICY_PENDING", "REFUSE_NATIVE_OBSERVATION_UNAVAILABLE",
    "REFUSE_KEYCHAIN_AUTHORIZATION_UNRESOLVED", "REFUSE_KEYCHAIN_SCOPE",
    "REFUSE_IDENTITY_MISMATCH", "REFUSE_UNRESOLVED",
}
OBSERVATION_OUTCOMES = IOS_OBSERVATION_OUTCOMES | {
    "ACCEPT_IDENTITY", "REFUSE_SIGNER_TRUST", "REFUSE_PROCESS_IDENTITY_UNSUPPORTED",
}
UUID_RE = re.compile(r"^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$")
HEX64_RE = re.compile(r"^[0-9a-f]{64}$")
TEAM_RE = re.compile(r"^[A-Z0-9]{10}$")
SERVICE_SID_RE = re.compile(r"^S-1-5-80(?:-[0-9]{1,10}){5}$")
GENERAL_SID_RE = re.compile(r"^S-1-[0-9]{1,15}(?:-[0-9]{1,10}){1,15}$")
PUBLISHER_ID_RE = re.compile(r"^[a-hj-km-np-tv-z0-9]{13}$", re.IGNORECASE)
PACKAGE_NAME_RE = re.compile(r"^[A-Za-z0-9.-]+$")
BUNDLE_RE = re.compile(r"^[A-Za-z0-9.-]+$")
APP_GROUP_RE = re.compile(r"^([A-Za-z0-9]{10})\.([A-Za-z0-9.-]+)$")
ROLE_TAG_RE = re.compile(r"^[A-Z0-9_]{1,64}$")
RESERVED = {
    ".", "..", "con", "prn", "aux", "nul",
    "com1", "com2", "com3", "com4", "com5", "com6", "com7", "com8", "com9",
    "lpt1", "lpt2", "lpt3", "lpt4", "lpt5", "lpt6", "lpt7", "lpt8", "lpt9",
}
RESERVED_PREFIXES = {r + "." for r in RESERVED if r not in (".", "..")}


class Refuse(Exception):
    def __init__(self, code: str):
        self.code = code
        super().__init__(code)


class Reader:
    def __init__(self, data: bytes):
        self.data = data
        self.pos = 0

    def take(self, n: int) -> bytes:
        if n < 0 or self.pos + n > len(self.data):
            raise Refuse("REFUSE_TRUNCATED")
        b = self.data[self.pos:self.pos + n]
        self.pos += n
        return b

    def int(self) -> int:
        v = struct.unpack(">I", self.take(4))[0]
        if v > 0x7FFFFFFF:
            raise Refuse("REFUSE_NONNEGATIVE")
        return v

    def long(self) -> int:
        v = struct.unpack(">Q", self.take(8))[0]
        if v > 0x7FFFFFFFFFFFFFFF:
            raise Refuse("REFUSE_NONNEGATIVE")
        return v

    def field(self) -> bytes:
        return self.take(self.int())

    def string(self) -> str:
        try:
            return self.field().decode("utf-8", "strict")
        except UnicodeDecodeError:
            raise Refuse("REFUSE_ENCODING")

    def finish(self) -> None:
        if self.pos != len(self.data):
            raise Refuse("REFUSE_TRAILING")


def i32(n: int) -> bytes:
    if not 0 <= n <= 0x7FFFFFFF:
        raise ValueError(n)
    return struct.pack(">I", n)


def i64(n: int) -> bytes:
    if not 0 <= n <= 0x7FFFFFFFFFFFFFFF:
        raise ValueError(n)
    return struct.pack(">Q", n)


def fld(b: bytes) -> bytes:
    return i32(len(b)) + b


def s(v: str) -> bytes:
    return fld(v.encode("utf-8"))


def frame(profile: str, domain: str, body: bytes) -> bytes:
    return s(profile) + s(domain) + body


def canonical_decimal(x: str) -> bool:
    return x == "0" or not x.startswith("0")


def text_categories_ok(v: str) -> bool:
    return "\x00" not in v and all(unicodedata.category(c) not in ("Cc", "Cf") for c in v)


def is_label(v: str) -> bool:
    try:
        b = v.encode("utf-8")
    except UnicodeEncodeError:
        return False
    return 1 <= len(b) <= 640 and text_categories_ok(v)


def check_label(v: str) -> None:
    try:
        b = v.encode("utf-8")
    except UnicodeEncodeError:
        raise Refuse("REFUSE_ENCODING")
    if len(b) > 640:
        raise Refuse("REFUSE_OVERSIZE")
    if len(b) < 1 or not text_categories_ok(v):
        raise Refuse("REFUSE_ENCODING")


def is_package_string(v: str, min_len: int, max_len: int) -> bool:
    if not min_len <= len(v) <= max_len or not PACKAGE_NAME_RE.fullmatch(v):
        return False
    low = v.lower()
    if low in RESERVED or low.startswith("xn--") or ".xn--" in low:
        return False
    if any(low.startswith(p) for p in RESERVED_PREFIXES):
        return False
    return not low.endswith(".")


def is_pfn(v: str) -> bool:
    if not 17 <= len(v) <= 64 or v.count("_") != 1:
        return False
    name, pub = v.split("_")
    return is_package_string(name, 3, 50) and bool(PUBLISHER_ID_RE.fullmatch(pub))


def is_aumid(v: str) -> bool:
    if not 20 <= len(v) <= 129 or v.count("!") != 1:
        return False
    pfn, rel = v.split("!")
    return is_pfn(pfn) and is_package_string(rel, 1, 64)


def is_service_sid(v: str) -> bool:
    if not 18 <= len(v) <= 63 or not SERVICE_SID_RE.fullmatch(v):
        return False
    return all(canonical_decimal(x) and int(x) <= 0xFFFFFFFF for x in v[9:].split("-"))


def is_general_sid(v: str) -> bool:
    if not 7 <= len(v) <= 184 or not GENERAL_SID_RE.fullmatch(v):
        return False
    parts = v[4:].split("-")
    return (
        canonical_decimal(parts[0]) and int(parts[0]) <= 281_474_976_710_655
        and all(canonical_decimal(x) and int(x) <= 0xFFFFFFFF for x in parts[1:])
    )


def is_signing_identifier(v: str) -> bool:
    try:
        b = v.encode("utf-8")
    except UnicodeEncodeError:
        return False
    return 1 <= len(b) <= 255 and text_categories_ok(v) and '"' not in v and "\\" not in v


def is_bundle_id(v: str) -> bool:
    if not 1 <= len(v) <= 255 or not BUNDLE_RE.fullmatch(v):
        return False
    return not (v.startswith(".") or v.endswith(".") or ".." in v)


def is_app_id_group(group: str, bundle: str) -> bool:
    if not 12 <= len(group) <= 266:
        return False
    m = APP_GROUP_RE.fullmatch(group)
    if not m:
        return False
    return is_bundle_id(m.group(2)) and m.group(2).lower() == bundle.lower()


def build_legacy_target(t: dict) -> bytes:
    return s(t["applicationId"]) + i32(t["applicationUid"]) + s(t["apkSignerSha256"]) + s(t["androidIdCommitment"])


def build_legacy_body(c: dict, t: dict, auth: dict, coords: dict) -> bytes:
    b = s(auth["rootId"]) + s(auth["rootDocumentDigest"]) + s(auth["issuerId"])
    b += s(auth["delegationDigest"]) + s(auth["installerId"])
    b += i64(c["installerRevision"]) + i64(c["delegationRevision"])
    b += b"".join(s(coords[k]) for k in COORD_ORDER)
    b += i64(c["serial"]) + fld(bytes.fromhex(auth["nonceHex"]))
    b += build_legacy_target(t)
    b += s(c["branchName"]) + i32(c["protection"]) + s(c["preparationPurpose"])
    return b


def build_legacy_record(c: dict, t: dict, auth: dict, coords: dict) -> bytes:
    return frame(PROFILE_V1, DOM_V1["preparation"], build_legacy_body(c, t, auth, coords))


def build_legacy_signing(c: dict, t: dict, auth: dict, coords: dict) -> bytes:
    return frame(PROFILE_V1, DOM_V1["signing_body"], i32(ROLE_V1) + fld(build_legacy_record(c, t, auth, coords)))


def build_legacy_envelope(c: dict, t: dict, auth: dict, coords: dict, sig: str) -> bytes:
    return frame(
        PROFILE_V1, DOM_V1["signed_document"],
        i32(ROLE_V1) + fld(build_legacy_record(c, t, auth, coords)) + fld(bytes.fromhex(sig)),
    )


def build_v2_identity(kind: str, ident: dict) -> bytes:
    if kind == "WINDOWS_PACKAGED_APP_V1":
        return s(ident["packageFamilyName"]) + s(ident["applicationUserModelId"])
    if kind == "WINDOWS_SERVICE_V1":
        return s(ident["serviceSid"]) + s(ident["serviceAccountSid"])
    if kind == "WINDOWS_PACKAGED_SERVICE_V1":
        return s(ident["packageFamilyName"]) + s(ident["applicationUserModelId"]) + s(ident["serviceSid"]) + s(ident["serviceAccountSid"])
    if kind in ("MACOS_SERVICE_V1", "MACOS_UI_V1"):
        return s(ident["signingIdentifier"]) + s(ident["teamIdentifier"]) + s(ident["designatedRequirementSha256"])
    if kind == "IOS_ACTIVE_APP_V1":
        return s(ident["bundleIdentifier"]) + s(ident["appIdGroup"])
    raise ValueError(kind)


def build_v2_target(kind: str, ident: dict, profile: str = PROFILE_V2, domain: str = DOM_V2["target"], fmt: int = 2, kind_text: str | None = None) -> bytes:
    return s(profile) + s(domain) + i32(fmt) + s(kind_text if kind_text is not None else kind) + build_v2_identity(kind, ident)


def build_v2_body(c: dict, kind: str, ident: dict, auth: dict, coords: dict, fmt: int = 2, kind_text: str | None = None,
                  target_override: bytes | None = None, target_profile: str = PROFILE_V2, target_domain: str = DOM_V2["target"],
                  target_fmt: int = 2) -> bytes:
    b = i32(fmt)
    b += s(auth["rootId"]) + s(auth["rootDocumentDigest"]) + s(auth["issuerId"])
    b += s(auth["delegationDigest"]) + s(auth["installerId"])
    b += i64(c["installerRevision"]) + i64(c["delegationRevision"])
    b += b"".join(s(coords[k]) for k in COORD_ORDER)
    b += i64(c["serial"]) + fld(bytes.fromhex(auth["nonceHex"]))
    b += fld(target_override if target_override is not None else build_v2_target(kind, ident, target_profile, target_domain, target_fmt, kind_text))
    b += s(c["branchName"]) + s(c["preparationPurpose"])
    return b


def build_v2_record(c: dict, kind: str, ident: dict, auth: dict, coords: dict, **kw) -> bytes:
    profile = kw.pop("prep_profile", PROFILE_V2)
    domain = kw.pop("prep_domain", DOM_V2["preparation"])
    return frame(profile, domain, build_v2_body(c, kind, ident, auth, coords, **kw))


def build_v2_signing(c: dict, kind: str, ident: dict, auth: dict, coords: dict, role_tag: str = ROLE_V2,
                     profile: str = PROFILE_V2, domain: str = DOM_V2["signing_body"], **kw) -> bytes:
    return frame(profile, domain, s(role_tag) + fld(build_v2_record(c, kind, ident, auth, coords, **kw)))


def build_v2_envelope(c: dict, kind: str, ident: dict, auth: dict, coords: dict, role_tag: str = ROLE_V2,
                      sig: str | None = None, profile: str = PROFILE_V2, domain: str = DOM_V2["signed_document"], **kw) -> bytes:
    sig = sig if sig is not None else VECTORS["v2"]["synthetic_signature_hex"]
    return frame(profile, domain, s(role_tag) + fld(build_v2_record(c, kind, ident, auth, coords, **kw)) + fld(bytes.fromhex(sig)))


def parse_legacy_target(data: bytes) -> dict:
    r = Reader(data)
    app = r.string()
    if not 1 <= len(app) <= 255 or not re.fullmatch(r"[A-Za-z0-9._]+", app):
        raise Refuse("REFUSE_GRAMMAR")
    uid = r.int()
    signer = r.string()
    if not HEX64_RE.fullmatch(signer):
        raise Refuse("REFUSE_GRAMMAR")
    commit = r.string()
    if not HEX64_RE.fullmatch(commit):
        raise Refuse("REFUSE_GRAMMAR")
    r.finish()
    return {"applicationId": app, "applicationUid": uid, "apkSignerSha256": signer, "androidIdCommitment": commit}


def parse_legacy_record(data: bytes) -> dict:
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
        v = r.string()
        if not UUID_RE.fullmatch(v):
            raise Refuse("REFUSE_GRAMMAR")
        coords.append(v)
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
    commit = r.string()
    if not HEX64_RE.fullmatch(commit):
        raise Refuse("REFUSE_GRAMMAR")
    target = {"applicationId": app, "applicationUid": uid, "apkSignerSha256": signer, "androidIdCommitment": commit}
    branch = r.string()
    check_label(branch)
    protection = r.int()
    if protection not in (0, 1, 2):
        raise Refuse("REFUSE_GRAMMAR")
    purpose = r.string()
    if purpose != "PREPARE_ORIGINAL_NATIVE_KEYS_ONLY_NO_ROOM_AUTHORITY":
        raise Refuse("REFUSE_GRAMMAR")
    r.finish()
    return {"target": target, "coordinates": coords, "branchName": branch, "protection": protection}


def parse_legacy_signing(data: bytes) -> dict:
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


def parse_legacy_envelope(data: bytes) -> dict:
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


def parse_v2_target(data: bytes) -> dict:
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
    ident = {}
    if kind == "WINDOWS_PACKAGED_APP_V1":
        ident["packageFamilyName"] = r.string()
        ident["applicationUserModelId"] = r.string()
        if not is_pfn(ident["packageFamilyName"]) or not is_aumid(ident["applicationUserModelId"]):
            raise Refuse("REFUSE_GRAMMAR")
        if ident["applicationUserModelId"].split("!", 1)[0].lower() != ident["packageFamilyName"].lower():
            raise Refuse("REFUSE_GRAMMAR")
    elif kind == "WINDOWS_SERVICE_V1":
        ident["serviceSid"] = r.string()
        ident["serviceAccountSid"] = r.string()
        if not is_service_sid(ident["serviceSid"]) or not is_general_sid(ident["serviceAccountSid"]):
            raise Refuse("REFUSE_GRAMMAR")
    elif kind == "WINDOWS_PACKAGED_SERVICE_V1":
        ident["packageFamilyName"] = r.string()
        ident["applicationUserModelId"] = r.string()
        ident["serviceSid"] = r.string()
        ident["serviceAccountSid"] = r.string()
        if not is_pfn(ident["packageFamilyName"]) or not is_aumid(ident["applicationUserModelId"]):
            raise Refuse("REFUSE_GRAMMAR")
        if ident["applicationUserModelId"].split("!", 1)[0].lower() != ident["packageFamilyName"].lower():
            raise Refuse("REFUSE_GRAMMAR")
        if not is_service_sid(ident["serviceSid"]) or not is_general_sid(ident["serviceAccountSid"]):
            raise Refuse("REFUSE_GRAMMAR")
    elif kind in ("MACOS_SERVICE_V1", "MACOS_UI_V1"):
        ident["signingIdentifier"] = r.string()
        ident["teamIdentifier"] = r.string()
        ident["designatedRequirementSha256"] = r.string()
        if not is_signing_identifier(ident["signingIdentifier"]):
            raise Refuse("REFUSE_GRAMMAR")
        if not TEAM_RE.fullmatch(ident["teamIdentifier"]):
            raise Refuse("REFUSE_GRAMMAR")
        if not HEX64_RE.fullmatch(ident["designatedRequirementSha256"]):
            raise Refuse("REFUSE_GRAMMAR")
    else:
        ident["bundleIdentifier"] = r.string()
        ident["appIdGroup"] = r.string()
        if not is_bundle_id(ident["bundleIdentifier"]):
            raise Refuse("REFUSE_GRAMMAR")
        if not is_app_id_group(ident["appIdGroup"], ident["bundleIdentifier"]):
            raise Refuse("REFUSE_GRAMMAR")
    r.finish()
    return {"kind": kind, "identity": ident}


def parse_v2_prep(data: bytes) -> dict:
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
    r.long()
    r.long()
    coords = []
    for _ in range(12):
        v = r.string()
        if not UUID_RE.fullmatch(v):
            raise Refuse("REFUSE_GRAMMAR")
        coords.append(v)
    if len(set(coords)) != 12:
        raise Refuse("REFUSE_DUPLICATE_COORDINATE")
    r.long()
    nonce = r.field()
    if len(nonce) != 32:
        raise Refuse("REFUSE_GRAMMAR")
    target = parse_v2_target(r.field())
    branch = r.string()
    check_label(branch)
    purpose = r.string()
    if purpose != "BIND_INSTALLED_NATIVE_IDENTITY_ONLY_NO_KEY_OR_ROOM_AUTHORITY":
        raise Refuse("REFUSE_GRAMMAR")
    r.finish()
    return target


def parse_v2_signing(data: bytes) -> dict:
    if len(data) > 65536:
        raise Refuse("REFUSE_OVERSIZE")
    r = Reader(data)
    if r.string() != PROFILE_V2:
        raise Refuse("REFUSE_PROFILE_UNSUPPORTED")
    if r.string() != DOM_V2["signing_body"]:
        raise Refuse("REFUSE_DOMAIN")
    if r.string() != ROLE_V2:
        raise Refuse("REFUSE_ROLE")
    body = r.field()
    if not body:
        raise Refuse("REFUSE_BODY_EMPTY")
    if len(body) > 65024:
        raise Refuse("REFUSE_OVERSIZE")
    r.finish()
    return parse_v2_prep(body)


def parse_v2_envelope(data: bytes) -> dict:
    if len(data) > 65536:
        raise Refuse("REFUSE_OVERSIZE")
    r = Reader(data)
    if r.string() != PROFILE_V2:
        raise Refuse("REFUSE_PROFILE_UNSUPPORTED")
    if r.string() != DOM_V2["signed_document"]:
        raise Refuse("REFUSE_DOMAIN")
    if r.string() != ROLE_V2:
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


def match_identity(parsed: dict, kind: str, expected: dict) -> None:
    if parsed["kind"] != kind:
        raise Refuse("REFUSE_TARGET_KIND")
    a, b = parsed["identity"], expected
    if kind in ("WINDOWS_PACKAGED_APP_V1", "WINDOWS_PACKAGED_SERVICE_V1"):
        if a["packageFamilyName"].lower() != b["packageFamilyName"].lower():
            raise Refuse("REFUSE_IDENTITY_MISMATCH")
        if a["applicationUserModelId"] != b["applicationUserModelId"]:
            raise Refuse("REFUSE_IDENTITY_MISMATCH")
    if kind in ("WINDOWS_SERVICE_V1", "WINDOWS_PACKAGED_SERVICE_V1"):
        if a["serviceSid"] != b["serviceSid"] or a["serviceAccountSid"] != b["serviceAccountSid"]:
            raise Refuse("REFUSE_IDENTITY_MISMATCH")
    if kind in ("MACOS_SERVICE_V1", "MACOS_UI_V1"):
        for k in ("signingIdentifier", "teamIdentifier", "designatedRequirementSha256"):
            if a[k] != b[k]:
                raise Refuse("REFUSE_IDENTITY_MISMATCH")
    if kind == "IOS_ACTIVE_APP_V1":
        if a["bundleIdentifier"].lower() != b["bundleIdentifier"].lower():
            raise Refuse("REFUSE_IDENTITY_MISMATCH")
        if a["appIdGroup"] != b["appIdGroup"]:
            raise Refuse("REFUSE_IDENTITY_MISMATCH")


TARGETS = {t["id"]: t for t in VECTORS["v2"]["targets"]}
PREPS = {p["id"]: p for p in VECTORS["v2"]["preparations"]}
SIGNING = {s["id"]: s for s in VECTORS["v2"]["signing"]}
CANONICAL_TARGET = {t["kind"]: t for t in VECTORS["v2"]["targets"] if t["variant"] == "CANONICAL"}
LEGACY = VECTORS["legacy"]
V2 = VECTORS["v2"]


def base_ident(base: str) -> tuple[str, dict]:
    if base in TARGETS:
        return TARGETS[base]["kind"], json.loads(json.dumps(TARGETS[base]["identity"]))
    if base in PREPS:
        return PREPS[base]["kind"], json.loads(json.dumps(PREPS[base]["identity"]))
    if base.startswith("V2-BODY-"):
        kind = next(k for k, v in SIGNING_BY_KIND().items() if v["id"] == base)
        return kind, json.loads(json.dumps(CANONICAL_TARGET[kind]["identity"]))
    if base.startswith("V2-ENV-"):
        body_id = "V2-BODY-" + base[len("V2-ENV-"):]
        kind = next(k for k, v in SIGNING_BY_KIND().items() if v["id"] == body_id)
        return kind, json.loads(json.dumps(CANONICAL_TARGET[kind]["identity"]))
    raise ValueError(base)


def SIGNING_BY_KIND() -> dict:
    # id is V2-BODY-<slug>; map by matching the canonical target order
    out = {}
    for t in VECTORS["v2"]["targets"]:
        if t["variant"] != "CANONICAL":
            continue
        slug = t["id"].replace("V2-TARGET-", "")
        out[t["kind"]] = next(s for s in VECTORS["v2"]["signing"] if s["id"] == "V2-BODY-" + slug)
    return out


def build_base(base: str, ov: dict) -> bytes:
    auth = json.loads(json.dumps(LEGACY["common"]["authority"]))
    coords = json.loads(json.dumps(LEGACY["common"]["coordinates"]))
    leg = json.loads(json.dumps({k: LEGACY["common"][k] for k in ("installerRevision", "delegationRevision", "serial", "branchName", "protection", "preparationPurpose")}))
    legt = json.loads(json.dumps(LEGACY["target"]))
    v2c = json.loads(json.dumps({k: V2["common"][k] for k in ("installerRevision", "delegationRevision", "serial", "branchName", "preparationPurpose")}))
    kind = None
    ident = None
    if base.startswith(("V2-TARGET-", "V2-PREP-", "V2-BODY-", "V2-ENV-")):
        kind, ident = base_ident(base)
    for key, val in ov.items():
        if key.startswith("identity."):
            ident[key[9:]] = val
        elif key.startswith("preparation."):
            name = key[12:]
            if name in ("rootId", "rootDocumentDigest", "issuerId", "delegationDigest", "installerId", "nonceHex"):
                auth[name] = val
            else:
                (leg if base.startswith("LEGACY") else v2c)[name] = val
        elif key.startswith("authority."):
            auth[key[10:]] = val
        elif key.startswith("coordinates."):
            coords[key[12:]] = val
        elif key.startswith("target."):
            (legt if base.startswith("LEGACY") else ident)[key[7:]] = val
    if base == "LEGACY-TARGET":
        return build_legacy_target(legt)
    if base == "LEGACY-PREP":
        return frame(ov.get("profile", PROFILE_V1), ov.get("domain", DOM_V1["preparation"]), build_legacy_body(leg, legt, auth, coords))
    if base in ("LEGACY-SIGN", "LEGACY-ENV"):
        rec = build_legacy_record(leg, legt, auth, coords)
        if "body_hex" in ov:
            rec = bytes.fromhex(ov["body_hex"])
        if base == "LEGACY-SIGN":
            return frame(ov.get("profile", PROFILE_V1), ov.get("domain", DOM_V1["signing_body"]), i32(ov.get("role", ROLE_V1)) + fld(rec))
        return frame(ov.get("profile", PROFILE_V1), ov.get("domain", DOM_V1["signed_document"]), i32(ov.get("role", ROLE_V1)) + fld(rec) + fld(bytes.fromhex(ov.get("signature_hex", LEGACY["synthetic_signature_hex"]))))
    target_override = None
    if "target_record_hex" in ov:
        target_override = bytes.fromhex(ov["target_record_hex"])
    elif any(k.startswith("target.") for k in ov) or any(k in ov for k in ("target_kind", "target_domain", "target_format_version", "target_profile")):
        target_override = build_v2_target(
            kind, ident,
            ov.get("target_profile", PROFILE_V2), ov.get("target_domain", DOM_V2["target"]),
            ov.get("target_format_version", 2), ov.get("target_kind", kind),
        )
    if base in TARGETS:
        return build_v2_target(
            kind, ident,
            ov.get("profile", PROFILE_V2), ov.get("domain", DOM_V2["target"]),
            ov.get("format_version", 2), ov.get("target_kind", kind),
        )
    if base.startswith("V2-PREP-"):
        return build_v2_record(
            v2c, kind, ident, auth, coords,
            prep_profile=ov.get("profile", PROFILE_V2), prep_domain=ov.get("domain", DOM_V2["preparation"]),
            fmt=ov.get("format_version", 2), kind_text=ov.get("target_kind", kind),
            target_override=target_override, target_profile=ov.get("target_profile", PROFILE_V2),
            target_domain=ov.get("target_domain", DOM_V2["target"]),
        )
    body = build_v2_body(
        v2c, kind, ident, auth, coords,
        fmt=ov.get("format_version", 2), kind_text=ov.get("target_kind", kind),
        target_override=target_override, target_profile=ov.get("target_profile", PROFILE_V2),
        target_domain=ov.get("target_domain", DOM_V2["target"]),
    )
    if "body_hex" in ov:
        body = bytes.fromhex(ov["body_hex"])
    if base.startswith("V2-BODY-"):
        return frame(ov.get("profile", PROFILE_V2), ov.get("domain", DOM_V2["signing_body"]), s(ov.get("role_tag", ROLE_V2)) + fld(body))
    return frame(
        ov.get("profile", PROFILE_V2), ov.get("domain", DOM_V2["signed_document"]),
        s(ov.get("role_tag", ROLE_V2)) + fld(body) + fld(bytes.fromhex(ov.get("signature_hex", V2["synthetic_signature_hex"]))),
    )


def evaluate(base: str, data: bytes) -> str:
    try:
        if base == "LEGACY-TARGET":
            match_legacy(parse_legacy_target(data))
        elif base == "LEGACY-PREP":
            match_legacy(parse_legacy_record(data)["target"])
        elif base == "LEGACY-SIGN":
            match_legacy(parse_legacy_signing(data)["target"])
        elif base == "LEGACY-ENV":
            match_legacy(parse_legacy_envelope(data)["target"])
        elif base.startswith("V2-TARGET-"):
            k, ident = base_ident(base)
            match_identity(parse_v2_target(data), k, ident)
        elif base.startswith("V2-PREP-"):
            k, ident = base_ident(base)
            match_identity(parse_v2_prep(data), k, ident)
        elif base.startswith("V2-BODY-"):
            k, ident = base_ident(base)
            match_identity(parse_v2_signing(data), k, ident)
        elif base.startswith("V2-ENV-"):
            k, ident = base_ident(base)
            match_identity(parse_v2_envelope(data), k, ident)
        else:
            raise SystemExit("no evaluator for " + base)
        return "ACCEPT_IDENTITY"
    except Refuse as e:
        return e.code


def match_legacy(parsed: dict) -> None:
    if parsed != LEGACY_TARGET:
        raise Refuse("REFUSE_IDENTITY_MISMATCH")


LEGACY_TARGET = LEGACY["target"]


def evaluate_consumer(consumer: str, data: bytes) -> str:
    try:
        if consumer == "LEGACY_V1_TARGET_MATCHER":
            parse_legacy_target(data)
        elif consumer == "LEGACY_V1_PREPARATION":
            parse_legacy_record(data)
        elif consumer == "V2_TARGET":
            parse_v2_target(data)
        elif consumer == "V2_PREPARATION":
            parse_v2_prep(data)
        else:
            raise SystemExit("unknown consumer " + consumer)
        return "ACCEPT_CONSUMER"
    except Refuse as e:
        return e.code


def apply_bytes(base_bytes: bytes, m: dict) -> bytes:
    op = m["operation"]
    if op == "append_hex":
        return base_bytes + bytes.fromhex(m["value_hex"]) * m.get("count", 1)
    if op == "truncate_last":
        return base_bytes[:-m["count"]]
    if op == "replace_hex":
        return base_bytes.replace(bytes.fromhex(m["find_hex"]), bytes.fromhex(m["value_hex"]), 1)
    raise SystemExit("bad bytes op " + op)


def check(cond: bool, msg: str) -> None:
    if not cond:
        raise SystemExit("FAIL: " + msg)


def compare_expected(name: str, b: bytes, expected: dict) -> None:
    check(b.hex() == expected["bytes_hex"], f"{name} bytes")
    check(len(b) == expected["length"], f"{name} length")
    check(hashlib.sha256(b).hexdigest() == expected["sha256"], f"{name} sha256")


def check_canonical() -> int:
    count = 0
    e = LEGACY["expected"]
    la = LEGACY["common"]["authority"]
    lc = LEGACY["common"]["coordinates"]
    lp = {k: LEGACY["common"][k] for k in ("installerRevision", "delegationRevision", "serial", "branchName", "protection", "preparationPurpose")}
    lt = LEGACY["target"]
    canonical = {
        "LEGACY-TARGET": build_legacy_target(lt),
        "LEGACY-BODY": build_legacy_body(lp, lt, la, lc),
        "LEGACY-RECORD": build_legacy_record(lp, lt, la, lc),
        "LEGACY-SIGN": build_legacy_signing(lp, lt, la, lc),
        "LEGACY-ENV": build_legacy_envelope(lp, lt, la, lc, LEGACY["synthetic_signature_hex"]),
    }
    for name, b in canonical.items():
        compare_expected("legacy " + name, b, e[name])
        count += 1
    check(len(canonical["LEGACY-SIGN"]) == 1190, "legacy signing full-record length")
    check(len(canonical["LEGACY-ENV"]) == 1262, "legacy envelope full-record length")
    check(len(canonical["LEGACY-RECORD"]) == len(canonical["LEGACY-SIGN"]) - 74, "legacy signing framing")
    check(len(canonical["LEGACY-RECORD"]) == len(canonical["LEGACY-ENV"]) - 146, "legacy envelope framing")
    for target in VECTORS["v2"]["targets"]:
        b = build_v2_target(target["kind"], target["identity"])
        compare_expected("v2 target " + target["id"], b, target["expected"])
        count += 1
    for p in VECTORS["v2"]["preparations"]:
        b = build_v2_record(_v2_prep_common(), p["kind"], p["identity"], _v2_auth(), _v2_coords())
        compare_expected("v2 prep " + p["id"], b, p["expected"])
        count += 1
    for s in VECTORS["v2"]["signing"]:
        kind = s["kind"]
        ident = CANONICAL_TARGET[kind]["identity"]
        sb = build_v2_signing(_v2_prep_common(), kind, ident, _v2_auth(), _v2_coords())
        env = build_v2_envelope(_v2_prep_common(), kind, ident, _v2_auth(), _v2_coords())
        compare_expected("v2 body " + s["id"], sb, s["signed_body"])
        compare_expected("v2 envelope " + s["id"], env, s["signed_envelope"])
        count += 2
    # exact cap controls
    for c in VECTORS["v2"]["cap_controls"]:
        b = build_cap(c["id"])
        check(len(b) == c["length"], f"cap {c['id']} length")
        check(hashlib.sha256(b).hexdigest() == c["sha256"], f"cap {c['id']} sha256")
        actual = evaluate(c["base"], b)
        check(actual == c["expected"], f"cap {c['id']} expected {c['expected']} got {actual}")
    # boundary negatives that do not need a mutation record
    check(evaluate("V2-TARGET-WIN-APP-MIN", build_v2_target("WINDOWS_PACKAGED_APP_V1", TARGETS["V2-TARGET-WIN-APP-MIN"]["identity"])) == "ACCEPT_IDENTITY", "AUMID 20 accepted")
    check(evaluate("V2-TARGET-WIN-APP-MAX", build_v2_target("WINDOWS_PACKAGED_APP_V1", TARGETS["V2-TARGET-WIN-APP-MAX"]["identity"])) == "ACCEPT_IDENTITY", "AUMID 129 accepted")
    check(evaluate("V2-TARGET-WIN-APP-REL-MIN", build_v2_target("WINDOWS_PACKAGED_APP_V1", TARGETS["V2-TARGET-WIN-APP-REL-MIN"]["identity"])) == "ACCEPT_IDENTITY", "relative ID 1 accepted")
    return count


def _v2_auth() -> dict:
    return json.loads(json.dumps(V2["common"]["authority"]))


def _v2_coords() -> dict:
    return json.loads(json.dumps(V2["common"]["coordinates"]))


def _v2_prep_common() -> dict:
    return json.loads(json.dumps({k: V2["common"][k] for k in ("installerRevision", "delegationRevision", "serial", "branchName", "preparationPurpose")}))


def build_cap(cid: str) -> bytes:
    max_target = bytes.fromhex(TARGETS["V2-TARGET-WIN-PKG-SVC-MAX"]["expected"]["bytes_hex"])
    prep = bytes.fromhex(PREPS["V2-PREP-WIN-APP"]["expected"]["bytes_hex"])
    if cid == "CAP-TARGET-8192-TRAILING":
        return max_target + b"\x00" * (8192 - len(max_target))
    if cid == "CAP-TARGET-8193-OVERSIZE":
        return max_target + b"\x00" * (8193 - len(max_target))
    if cid == "CAP-PREP-65024-TRAILING":
        return prep + b"\x00" * (65024 - len(prep))
    if cid == "CAP-PREP-65025-OVERSIZE":
        return prep + b"\x00" * (65025 - len(prep))
    body = prep + b"\x00" * (65024 - len(prep))
    body25 = prep + b"\x00" * (65025 - len(prep))
    if cid == "CAP-BODY-65024-TRAILING":
        return frame(PROFILE_V2, DOM_V2["signing_body"], s(ROLE_V2) + fld(body))
    if cid == "CAP-BODY-65025-OVERSIZE":
        return frame(PROFILE_V2, DOM_V2["signing_body"], s(ROLE_V2) + fld(body25))
    if cid == "CAP-ENV-65536-TRAILING":
        env = frame(PROFILE_V2, DOM_V2["signed_document"], s(ROLE_V2) + fld(body) + fld(bytes.fromhex(V2["synthetic_signature_hex"])))
        return env + b"\x00" * (65536 - len(env))
    if cid == "CAP-ENV-65537-OVERSIZE":
        env = frame(PROFILE_V2, DOM_V2["signed_document"], s(ROLE_V2) + fld(body) + fld(bytes.fromhex(V2["synthetic_signature_hex"])))
        return env + b"\x00" * (65537 - len(env))
    raise SystemExit("unknown cap " + cid)


def check_mutations() -> int:
    ids = [m["id"] for m in VECTORS["mutations"]]
    check(len(ids) == len(set(ids)), "duplicate mutation IDs")
    group_ids = {i for ids in VECTORS["vector_groups"].values() for i in ids}
    mutation_ids = set(ids)
    check(mutation_ids <= group_ids, "unreferenced mutation IDs")
    count = 0
    for m in VECTORS["mutations"]:
        if m["kind"] == "cross_version":
            source = TARGETS.get(m["source"]) or PREPS.get(m["source"])
            if source:
                b = bytes.fromhex(source["expected"]["bytes_hex"])
            elif m["source"] == "LEGACY-TARGET":
                b = build_legacy_target(LEGACY_TARGET)
            elif m["source"] == "LEGACY-PREP":
                b = build_legacy_record(
                    {k: LEGACY["common"][k] for k in ("installerRevision", "delegationRevision", "serial", "branchName", "protection", "preparationPurpose")},
                    LEGACY_TARGET, LEGACY["common"]["authority"], LEGACY["common"]["coordinates"],
                )
            else:
                raise SystemExit("unknown cross source " + m["source"])
            check(len(b) == m["source_length"], f"{m['id']} source length")
            check(hashlib.sha256(b).hexdigest() == m["source_sha256"], f"{m['id']} source sha256")
            actual = evaluate_consumer(m["consumer"], b)
            check(actual == m["expected"], f"{m['id']} expected {m['expected']} got {actual}")
            count += 1
            continue
        if m["kind"] == "factory":
            check(m["expected"] in FACTORY_MAP.values(), f"{m['id']} factory outcome")
            check(FACTORY_MAP.get((m["target"], m["factory"])) == m["expected"], f"{m['id']} factory mapping")
            count += 1
            continue
        if m["kind"] == "observation":
            check(m["current_expected"] in OBSERVATION_OUTCOMES, f"{m['id']} observation outcome")
            if "p1_yes_expected" in m:
                check(m["p1_yes_expected"] in OBSERVATION_OUTCOMES, f"{m['id']} p1 outcome")
                check(VECTORS["ios"]["policy_decision"]["status"] == "PENDING_LEAD_OWNER_CONFIRMATION", f"{m['id']} P1 pending")
            count += 1
            continue
        if m["kind"] == "bytes":
            b = apply_bytes(build_base(m["base"], {}), m)
        elif "fields" in m:
            b = build_base(m["base"], m["fields"])
        else:
            b = build_base(m["base"], {m["field"]: m["value"]})
        check(len(b) == m["mutated_length"], f"{m['id']} length")
        check(hashlib.sha256(b).hexdigest() == m["mutated_sha256"], f"{m['id']} sha256")
        actual = evaluate(m["base"], b)
        check(actual == m["expected"], f"{m['id']} expected {m['expected']} got {actual}")
        count += 1
    return count


FACTORY_MAP = {
    ("OTHER", "WINDOWS_UI"): "REFUSE_TARGET_KIND",
    ("UNKNOWN", "WINDOWS_UI"): "REFUSE_TARGET_KIND",
    ("", "WINDOWS_UI"): "REFUSE_TARGET_KIND",
    ("ANDROID_V1", "V2_IDENTITY"): "REFUSE_TARGET_KIND",
    ("WINDOWS_PACKAGED_APP_V1", "MACOS_UI"): "REFUSE_PLATFORM_MISMATCH",
    ("MACOS_SERVICE_V1", "MACOS_UI"): "REFUSE_ROLE_MISMATCH",
    ("MACOS_UI_V1", "MACOS_SERVICE"): "REFUSE_ROLE_MISMATCH",
    ("WINDOWS_PACKAGED_APP_V1", "WINDOWS_SERVICE"): "REFUSE_ROLE_MISMATCH",
    ("IOS_ACTIVE_APP_V1", "WINDOWS_UI"): "REFUSE_PLATFORM_MISMATCH",
    ("IOS_ACTIVE_APP_V1", "IOS_EXTENSION_APP"): "REFUSE_NATIVE_OBSERVATION_UNAVAILABLE",
    ("IOS_APP_CONTEXT_V1", "IOS_ACTIVE_APP"): "REFUSE_NON_EXCLUSIVE_CONTEXT",
}


def check_negative_controls() -> None:
    # Meaningful malformed-DATA controls; these are checks of the static grammar,
    # not runtime or native evidence.
    target = bytes.fromhex(LEGACY["expected"]["LEGACY-TARGET"]["bytes_hex"])
    check(evaluate("LEGACY-TARGET", target) == "ACCEPT_IDENTITY", "legacy target accepts")
    check(evaluate("LEGACY-TARGET", target + b"\x00") == "REFUSE_TRAILING", "legacy target trailing")
    check(evaluate("LEGACY-TARGET", target[:-1]) == "REFUSE_TRUNCATED", "legacy target truncated")
    bad = bytearray(target)
    bad[4] ^= 0x01
    check(evaluate("LEGACY-TARGET", bytes(bad)) in ("REFUSE_GRAMMAR", "REFUSE_IDENTITY_MISMATCH"), "legacy target changed byte")
    check(evaluate("LEGACY-TARGET", b"") == "REFUSE_TRUNCATED", "legacy target empty")
    check(evaluate("LEGACY-PREP", b"\x00" * 65025) == "REFUSE_OVERSIZE", "legacy prep cap")
    check(evaluate("V2-TARGET-WIN-APP", b"\x00" * 8193) == "REFUSE_OVERSIZE", "v2 target cap")
    check(evaluate("V2-PREP-WIN-APP", b"\x00" * 65025) == "REFUSE_OVERSIZE", "v2 prep cap")
    check(evaluate("V2-BODY-WIN-APP", b"\x00" * 65537) == "REFUSE_OVERSIZE", "v2 body outer cap")
    check(evaluate("V2-ENV-WIN-APP", b"\x00" * 65537) == "REFUSE_OVERSIZE", "v2 envelope cap")
    aumid19 = build_v2_target("WINDOWS_PACKAGED_APP_V1", {"packageFamilyName": "Aaa_aaaaaaaaaaaaa", "applicationUserModelId": "Aaa_aaaaaaaaaaaaa!A"})
    check(evaluate("V2-TARGET-WIN-APP-MIN", aumid19) == "REFUSE_GRAMMAR", "AUMID 19 refused")
    wildcard = build_v2_target("IOS_ACTIVE_APP_V1", {"bundleIdentifier": "com.ukkera.pos.synthetic.ios", "appIdGroup": "Z9Y8X7W6V5.com.ukkera.pos.synthetic.*"})
    check(evaluate("V2-TARGET-IOS", wildcard) == "REFUSE_GRAMMAR", "wildcard App ID refused")
    self_signed = next(m for m in VECTORS["mutations"] if m["id"] == "MAC-OBS-SELF-SIGNED-COPIED")
    check(self_signed["current_expected"] == "REFUSE_SIGNER_TRUST", "self-signed copied-field negative")
    jvm = next(m for m in VECTORS["mutations"] if m["id"] == "MAC-OBS-GENERIC-JVM")
    check(jvm["current_expected"] == "REFUSE_PROCESS_IDENTITY_UNSUPPORTED", "generic JVM negative")
    restore = next(m for m in VECTORS["mutations"] if m["id"] == "IOS-OBS-SAME-DEVICE-RESTORE")
    check(restore["current_expected"] == "REFUSE_POLICY_PENDING", "P1 pending on same-device restore")
    check(restore["p1_yes_expected"] == "ACCEPT_IOS_IDENTITY", "same-device restore conditional accept")
    migration = next(m for m in VECTORS["mutations"] if m["id"] == "IOS-OBS-OTHER-DEVICE-MIGRATION")
    check(migration["current_expected"] == "REFUSE_UNRESOLVED", "other-device migration not preserved")


def check_structure() -> None:
    check(VECTORS["design_id"] == "foundation-installed-application-identity-v3", "vectors design ID")
    check(VECTORS["version"] == 3, "vectors version")
    check(VECTORS["status"] == "FROZEN_SPECIFICATION_NOT_RUN", "vectors status")
    check(VECTORS["legacy"]["profile_id"] == PROFILE_V1, "legacy profile")
    check(VECTORS["legacy"]["domains"] == DOM_V1, "legacy domains")
    check(VECTORS["legacy"]["role_id"] == ROLE_V1, "legacy role")
    check(VECTORS["legacy"]["boundary"]["body_bytes"] == "ENTIRE_FRAMED_NATIVE_PREPARATION_V1_RECORD", "legacy boundary")
    check(VECTORS["v2"]["profile_id"] == PROFILE_V2, "v2 profile")
    check(VECTORS["v2"]["domains"] == DOM_V2, "v2 domains")
    check(VECTORS["v2"]["role_tag"] == ROLE_V2, "v2 role tag")
    check(VECTORS["v2"]["format_version"] == 2, "v2 format version")
    check(VECTORS["v2"]["boundary"]["body_bytes"] == "ENTIRE_FRAMED_NATIVE_PREPARATION_V2_RECORD", "v2 boundary")
    check(VECTORS["ios"]["target_kind"] == "IOS_ACTIVE_APP_V1", "iOS target kind")
    check(VECTORS["ios"]["policy_decision"]["id"] == "P1", "P1 id")
    check(VECTORS["ios"]["policy_decision"]["status"] == "PENDING_LEAD_OWNER_CONFIRMATION", "P1 pending")
    check(VECTORS["ios"]["policy_decision"]["recommended"] == "NO_RECOMMENDATION_POLICY_LEFT_TO_OWNER", "P1 not chosen")
    check("same-bundle-ID" in VECTORS["ios"]["policy_decision"]["question"], "P1 same-bundle question")
    check("different-bundle" in VECTORS["ios"]["policy_decision"]["rejected_without_policy"].lower(), "P1 rejected different-bundle")
    for k in KINDS:
        check(k in {t["kind"] for t in VECTORS["v2"]["targets"]}, f"missing target kind {k}")
    check("ANDROID_V1" not in {t["kind"] for t in VECTORS["v2"]["targets"]}, "no V2 Android kind")
    codes = set(VECTORS.get("refusal_codes", []))
    if not codes:
        codes = set(FIXTURES["refusal"]["codes"]) if FIXTURES else set()
    for m in VECTORS["mutations"]:
        exp = m.get("expected") or m.get("current_expected")
        if exp and exp.startswith("REFUSE_"):
            check(exp in codes, f"unknown refusal code {exp}") if codes else None
    # vector groups must be nonempty and reference known ids
    known = mutation_ids = {m["id"] for m in VECTORS["mutations"]}
    known |= set(TARGETS) | set(PREPS) | set(SIGNING) | {c["id"] for c in VECTORS["v2"]["cap_controls"]} | {"LEGACY-TARGET", "LEGACY-BODY", "LEGACY-RECORD", "LEGACY-SIGN", "LEGACY-ENV", "P1"}
    known |= {t["id"] for t in (FIXTURES["transitions"] if FIXTURES else [])}
    for ref, ids in VECTORS["vector_groups"].items():
        check(bool(ids), f"empty vector group {ref}")
        for i in ids:
            check(i in known, f"unknown vector id {i} in {ref}")


def check_fixtures() -> None:
    check(FIXTURES is not None, "fixtures.json missing")
    check(FIXTURES["design_id"] == "foundation-installed-application-identity-v3", "fixtures design ID")
    check(FIXTURES["version"] == 3, "fixtures version")
    check(FIXTURES["status"] == "FROZEN_SPECIFICATION_NOT_RUN", "fixtures status")
    check(FIXTURES["ios"]["status"] == "BOUNDED_ACTIVE_APP_PROFILE_CONDITIONAL_ON_P1", "iOS status")
    check(FIXTURES["ios"]["policy_decision"]["status"] == "PENDING_LEAD_OWNER_CONFIRMATION", "fixtures P1 pending")
    check(FIXTURES["ios"]["policy_decision"] == VECTORS["ios"]["policy_decision"], "P1 agreement")
    check("same-bundle-ID" in FIXTURES["ios"]["policy_decision"]["question"], "fixtures P1 question")
    check(len(FIXTURES["coordinates"]) == 12, "coordinate count")
    check(len(set(FIXTURES["coordinates"].values())) == 12, "coordinate distinctness")
    for k in COORD_ORDER:
        check(FIXTURES["coordinates"][k] == VECTORS["legacy"]["common"]["coordinates"][k] == VECTORS["v2"]["common"]["coordinates"][k], f"coordinate mismatch {k}")
    check(FIXTURES["coverage"]["android_legacy_unchanged"] is True, "legacy unchanged")
    check(FIXTURES["coverage"]["v2_has_no_android_kind"] is True, "no Android V2")
    check(FIXTURES["coverage"]["ios_identity_profile"] == "IOS_ACTIVE_APP_V1", "iOS coverage")
    check(FIXTURES["coverage"]["ios_identity_status"] == "BOUNDED_ACTIVE_APP_PROFILE_CONDITIONAL_ON_P1", "iOS coverage status")
    check(FIXTURES["execution"]["case_status_default"] == "NOT_RUN", "not run")
    check(VECTORS["execution"]["signature_verification"] == "NOT_RUN", "signature not run")
    # iOS keychain semantics and P1 scope
    neg = " ".join(FIXTURES["ios"]["negative_facts"]).lower()
    for needle in ("not team id", "errsecmissingentitlement", "same-bundle", "different-bundle", "no seccode/sectask", "not mandatory", "read-only"):
        check(needle in neg, f"iOS negative fact missing {needle}")
    transition_ids = {t["id"] for t in FIXTURES["transitions"]}
    for tid in ("T-IOS-SAME-DEVICE-RESTORE", "T-IOS-SAME-DEVICE-RESTORE-KEY-ABSENT",
                "T-IOS-OTHER-DEVICE-MIGRATION", "T-IOS-SAME-BUNDLE-P1",
                "T-IOS-DIFFERENT-BUNDLE-GROUP", "T-IOS-IDFV", "T-IOS-ROLE",
                "T-IOS-DEVICE", "T-IOS-GROUP", "T-IOS-CONTEXT", "T-IOS-V1-CONTEXT"):
        check(tid in transition_ids, f"missing transition {tid}")
    check(FIXTURES["transitions"][0]["id"] == "T-RESTART", "transition order/start")
    for tid in VECTORS["vector_groups"]["ios.transitions"]:
        check(tid in transition_ids, f"unknown iOS transition vector {tid}")
    # iOS marker semantics
    marker = FIXTURES["ios"]["marker"]
    check(marker["accessible"].endswith("ThisDeviceOnly"), "iOS marker device-only")
    check(marker["synchronizable"] is False, "iOS marker not synchronizable")
    check(marker["value"] == "UKKERA_IOS_APP_ID_GROUP_MARKER_V1", "iOS marker value")
    # AUMID official-bound facts
    ab = FIXTURES["aumid_boundary"]
    check(ab["aumid_min"] == 20 and ab["aumid_max"] == 129, "AUMID content bounds")
    check(ab["official_aumid_min_constant"] == 21 and ab["official_aumid_max_constant"] == 130, "AUMID official constants")
    check(ab["relative_id_min"] == 1 and ab["relative_id_max"] == 64, "relative ID bounds")
    check("con" in ab["reserved"] and "lpt9" in ab["reserved"], "package-string reserved names")
    # macOS/Windows trust facts
    trust = FIXTURES["trust"]
    check(trust["macos"]["anchor"] == "ANCHOR_APPLE_GENERIC", "macOS anchor")
    check("anchor apple generic" in trust["macos"]["requirement_template"], "macOS requirement anchor")
    check("certificate leaf[subject.OU]" in trust["macos"]["requirement_template"], "macOS requirement team")
    check("not NULL" in trust["macos"]["requirement_note"], "macOS requirement not NULL")
    check("self-signed" in trust["macos"]["self_signed_rule"].lower(), "macOS self-signed rule")
    check(trust["macos"]["process_rule"] == "SIGNED_PACKAGED_LAUNCHER_MAIN_EXECUTABLE", "macOS process rule")
    check("generic/shared JVM" in trust["macos"]["generic_jvm_rule"], "macOS JVM rule")
    check(trust["windows"]["policy"] == "OS_INSTALL_SIGNATURE_AND_TRUSTED_ROOT", "Windows trust policy")
    check("self-signed" in trust["windows"]["self_signed_rule"].lower(), "Windows self-signed rule")
    check(trust["windows"]["token_rule"] == "PROCESS_TOKEN_NOT_THREAD_TOKEN", "Windows token rule")
    check("OpenThreadToken" in trust["windows"]["impersonation_rule"], "Windows thread token rule")
    check(trust["ios"]["residual"] == "SAME_TEAM_SAME_BUNDLE_ID_UPDATE", "iOS residual")
    # Role wording: iOS one binary, Windows/macOS/Android distinct UI identity.
    roles = FIXTURES["roles"]
    check("single active app binary" in roles["client_ui"], "iOS single-binary role wording")
    check("Windows/macOS/Android" in roles["client_ui"] and "distinct" in roles["client_ui"], "non-iOS distinct role wording")
    # fixtures referenced by case_index
    fids = {x["id"] for x in FIXTURES["fixtures"]}
    referenced = {fid for e in FIXTURES["case_index"] for fid in e["fixtures"]}
    check(referenced == fids, "unreferenced or missing fixture IDs")
    for e in FIXTURES["case_index"]:
        for vid in e["vectors"]:
            check(vid in VECTORS["vector_groups"], f"{e['id']} missing vector group {vid}")
    all_case_vectors = {vid for e in FIXTURES["case_index"] for vid in e["vectors"]}
    check(set(VECTORS["vector_groups"]) <= all_case_vectors, "unreferenced vector group")


def check_cases() -> None:
    check(bool(CASES_TEXT), "cases.md missing")
    case_ids = re.findall(r"^## (E3-008-\d{3}) —", CASES_TEXT, re.MULTILINE)
    check(len(case_ids) == 36, f"case count {len(case_ids)}")
    check(len(set(case_ids)) == len(case_ids), "duplicate case IDs")
    index_ids = [x["id"] for x in FIXTURES["case_index"]]
    check(case_ids == index_ids, "cases.md and case_index order/IDs differ")
    allowed_scenarios = {"OWN-01", "OWN-02", "REL-01", "REL-05", "REL-06", "REL-07", "UX-01", "UX-03", "UX-04", "UX-06"}
    allowed_gates = {"Q-DB-01", "Q-DB-02", "Q-DB-05", "Q-DB-08", "Q-DB-10", "Q-SEC-01", "Q-SEC-02", "Q-SEC-03", "Q-SEC-07", "Q-SEC-09", "Q-SEC-10", "Q-RES-04", "Q-RES-10", "Q-RES-13"}
    for entry in FIXTURES["case_index"]:
        check(set(entry["scenario_refs"]) <= allowed_scenarios, f"{entry['id']} scenario ref")
        check(set(entry["gate_refs"]) <= allowed_gates, f"{entry['id']} gate ref")
        check(entry["status"] == "NOT_RUN", f"{entry['id']} status")
    check("NOT RUN" in CASES_TEXT, "cases runtime status")
    check("P1" in CASES_TEXT, "cases P1")
    check("trusted anchor" in CASES_TEXT.lower() or "anchor apple" in CASES_TEXT.lower(), "cases macOS anchor")
    check("same-device restore" in CASES_TEXT.lower(), "cases same-device restore")
    check("AUMID" in CASES_TEXT, "cases AUMID")
    check("impersonation" in CASES_TEXT.lower(), "cases impersonation")


def check_manifest() -> None:
    check(MANIFEST is not None, "manifest missing")
    check(MANIFEST["design_id"] == "foundation-installed-application-identity-v3", "manifest design ID")
    check(MANIFEST["version"] == 3, "manifest version")
    check(MANIFEST["status"] == "FROZEN_SPECIFICATION_NOT_RUN", "manifest status")
    check(MANIFEST["runtime_status"] == "NOT_RUN", "manifest runtime")
    check(MANIFEST["policy_status"] == "P1_PENDING", "manifest P1")
    counts = MANIFEST["counts"]
    check(counts["cases"] == len(FIXTURES["case_index"]), "manifest cases")
    check(counts["fixtures"] == len(FIXTURES["fixtures"]), "manifest fixtures")
    check(counts["targets"] == len(VECTORS["v2"]["targets"]), "manifest targets")
    check(counts["preparations"] == len(VECTORS["v2"]["preparations"]), "manifest preparations")
    check(counts["signing_vectors"] == len(VECTORS["v2"]["signing"]), "manifest signing")
    check(counts["cap_controls"] == len(VECTORS["v2"]["cap_controls"]), "manifest caps")
    check(counts["canonical_vectors"] == 42, "manifest canonical count")
    check(counts["mutations_total"] == len(VECTORS["mutations"]), "manifest mutation total")
    check(counts["legacy_mutations"] == 40, "manifest legacy mutations")
    check(counts["factory_mutations"] == sum(1 for m in VECTORS["mutations"] if m["kind"] == "factory"), "manifest factory")
    check(counts["cross_version_mutations"] == sum(1 for m in VECTORS["mutations"] if m["kind"] == "cross_version"), "manifest cross-version")
    check(counts["observation_cases"] == sum(1 for m in VECTORS["mutations"] if m["kind"] == "observation"), "manifest observations")
    check(counts["v2_mutations"] == sum(1 for m in VECTORS["mutations"] if m.get("base", "").startswith("V2-")), "manifest v2 mutations")
    check(len(MANIFEST["files"]) == 10, "manifest file count")
    for entry in MANIFEST["files"]:
        p = ROOT / entry["path"]
        check(p.exists(), f"manifest file missing {entry['path']}")
        b = p.read_bytes()
        check(len(b) == entry["bytes"], f"manifest bytes {entry['path']}")
        check(hashlib.sha256(b).hexdigest() == entry["sha256"], f"manifest sha256 {entry['path']}")
    # separate manifest hash, outside self-hash recursion
    b = (ROOT / "manifest.json").read_bytes()
    expected_line = hashlib.sha256(b).hexdigest()
    check(MANIFEST_HASH.split()[0] == expected_line, "manifest.sha256 mismatch")
    check(MANIFEST_HASH.split()[-1] == "manifest.json", "manifest.sha256 path")
    # preserved v2 nine files, including its manifest hash, outside our manifest recursion
    check(len(MANIFEST["preserved_v2"]) == 9, "preserved v2 file count")
    for entry in MANIFEST["preserved_v2"]:
        check(len(entry["sha256"]) == 64, f"preserved v2 hash {entry['path']}")


def check_text() -> None:
    joined = "\n".join([README, CONTRACT, TRUST, IOS_ADJ, P1_TEXT, CASES_TEXT])
    for bad in ("/root/", "/home/", ".workspace/", "C:\\Users", "BEGIN PRIVATE KEY", "ghp_", "AKIA"):
        check(bad not in joined, f"private/path material: {bad}")
    check("NOT RUN" in joined, "runtime status missing")
    check("P1" in joined, "P1 missing")
    check("anchor apple generic" in joined.lower(), "macOS anchor missing")
    check("same-device" in joined.lower(), "same-device restore missing")
    check("impersonation" in joined.lower(), "impersonation missing")
    check("different-bundle" in joined.lower(), "different-bundle P1 scope missing")
    check("static pass" in joined.lower() or "static" in joined.lower(), "static wording")
    if P1_TEXT:
        check("PENDING" in P1_TEXT, "P1 decision record pending")
        check("same-bundle-ID" in P1_TEXT, "P1 decision record question")
        check("Windows" in P1_TEXT and "macOS" in P1_TEXT, "P1 scope separation")


def main() -> int:
    check_structure()
    canonical = check_canonical()
    mutations = check_mutations()
    check_negative_controls()
    if FIXTURES:
        check_fixtures()
    if CASES_TEXT:
        check_cases()
    if MANIFEST:
        check_manifest()
    check_text()
    print("PASS: E3-008 identity v3 static design validation")
    print(f"  canonical vectors: {canonical}")
    print(f"  cap controls: {len(VECTORS['v2']['cap_controls'])}")
    print(f"  mutations: {mutations}")
    print(f"  cases: {len(FIXTURES['case_index']) if FIXTURES else 'n/a'} (all NOT_RUN)")
    print(f"  targets: {len(VECTORS['v2']['targets'])}; preparations: {len(VECTORS['v2']['preparations'])}; signing: {len(VECTORS['v2']['signing'])}")
    print(f"  iOS target kind: {VECTORS['ios']['target_kind']} (P1 pending)")
    print(f"  manifest files checked: {len(MANIFEST['files']) if MANIFEST else 'n/a'}; manifest.sha256 checked: {'yes' if MANIFEST_HASH else 'no'}")
    print("  runtime/native/signature/trust verification: NOT RUN")
    return 0


if __name__ == "__main__":
    sys.exit(main())
