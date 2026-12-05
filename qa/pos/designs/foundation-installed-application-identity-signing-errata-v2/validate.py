#!/usr/bin/env python3
"""Independent static validator for the E3-008 signing errata v1. ..."""
import argparse
import os
import sys

import hashlib
import json
import re
import struct
import unicodedata

PROFILE_V1 = "ukkera.installation/self-owned-local-p256/v1"
PROFILE_V2 = "ukkera.installation/self-owned-local-p256/v2"
DOM_V1 = {"preparation": "native-preparation/v1", "signing": "signed-body/v1", "envelope": "signed-document/v1"}
DOM_V2 = {"target": "native-target/v2", "preparation": "native-preparation/v2", "signing": "signed-body/v2", "envelope": "signed-document/v2"}
ROLE_V1 = 3
ROLE_V2 = "INSTALLED_NATIVE_IDENTITY_PREPARATION_V2"
COORD = ["allocationId", "organizationId", "companyId", "branchId", "installationId",
         "assignmentId", "deviceId", "storageInstanceId", "storageKeyId", "pepperKeyId",
         "targetSigningKeyId", "firstActorId"]
V2_KINDS = ["WINDOWS_PACKAGED_APP_V1", "WINDOWS_SERVICE_V1", "WINDOWS_PACKAGED_SERVICE_V1",
            "MACOS_SERVICE_V1", "MACOS_UI_V1", "IOS_ACTIVE_APP_V1"]
PURPOSE_V2 = "BIND_INSTALLED_NATIVE_IDENTITY_ONLY_NO_KEY_OR_ROOM_AUTHORITY"


def sha(b: bytes) -> str:
    return hashlib.sha256(b).hexdigest()


def i32(n: int) -> bytes:
    assert 0 <= n <= 0x7FFFFFFF
    return struct.pack(">I", n)


def i64(n: int) -> bytes:
    assert 0 <= n <= 0x7FFFFFFFFFFFFFFF
    return struct.pack(">Q", n)


def fld(b: bytes) -> bytes:
    return i32(len(b)) + b


def s(v: str) -> bytes:
    return fld(v.encode("utf-8"))


def frame(profile: str, domain: str, body: bytes) -> bytes:
    return s(profile) + s(domain) + body


def identity_bytes(kind: str, ident: dict) -> bytes:
    if kind == "WINDOWS_PACKAGED_APP_V1":
        return s(ident["packageFamilyName"]) + s(ident["applicationUserModelId"])
    if kind == "WINDOWS_SERVICE_V1":
        return s(ident["serviceSid"]) + s(ident["serviceAccountSid"])
    if kind == "WINDOWS_PACKAGED_SERVICE_V1":
        return (s(ident["packageFamilyName"]) + s(ident["applicationUserModelId"]) +
                s(ident["serviceSid"]) + s(ident["serviceAccountSid"]))
    if kind in ("MACOS_SERVICE_V1", "MACOS_UI_V1"):
        return s(ident["signingIdentifier"]) + s(ident["teamIdentifier"]) + s(ident["designatedRequirementSha256"])
    if kind == "IOS_ACTIVE_APP_V1":
        return s(ident["bundleIdentifier"]) + s(ident["appIdGroup"])
    raise ValueError(kind)


def build_target(kind: str, ident: dict, profile: str = PROFILE_V2, domain: str = DOM_V2["target"],
                 fmt: int = 2, kind_text: str | None = None) -> bytes:
    return frame(profile, domain, i32(fmt) + s(kind_text if kind_text is not None else kind) + identity_bytes(kind, ident))


def build_v2_body(kind: str, ident: dict, common: dict, auth: dict, coords: dict,
                  target_bytes: bytes | None = None) -> bytes:
    b = i32(2)
    b += s(auth["rootId"]) + s(auth["rootDocumentDigest"]) + s(auth["issuerId"])
    b += s(auth["delegationDigest"]) + s(auth["installerId"])
    b += i64(common["installerRevision"]) + i64(common["delegationRevision"])
    b += b"".join(s(coords[k]) for k in COORD)
    b += i64(common["serial"]) + fld(bytes.fromhex(auth["nonceHex"]))
    b += fld(target_bytes if target_bytes is not None else build_target(kind, ident))
    b += s(common["branchName"]) + s(PURPOSE_V2)
    return b


def build_v2_prep(kind: str, ident: dict, common: dict, auth: dict, coords: dict,
                  target_bytes: bytes | None = None) -> bytes:
    return frame(PROFILE_V2, DOM_V2["preparation"], build_v2_body(kind, ident, common, auth, coords, target_bytes))


def build_v2_sign(kind: str, ident: dict, common: dict, auth: dict, coords: dict,
                  body_override: bytes | None = None) -> bytes:
    rec = build_v2_prep(kind, ident, common, auth, coords)
    body = rec if body_override is None else body_override
    return frame(PROFILE_V2, DOM_V2["signing"], s(ROLE_V2) + fld(body))


def build_v2_env(kind: str, ident: dict, common: dict, auth: dict, coords: dict,
                 sig_hex: str, body_override: bytes | None = None) -> bytes:
    rec = build_v2_prep(kind, ident, common, auth, coords)
    body = rec if body_override is None else body_override
    return frame(PROFILE_V2, DOM_V2["envelope"], s(ROLE_V2) + fld(body) + fld(bytes.fromhex(sig_hex)))


def post_framing_body(prep_record: bytes) -> bytes:
    off = 4 + len(PROFILE_V2.encode())
    off += 4 + len(DOM_V2["preparation"].encode())
    return prep_record[off:]


# ---- outer structure and exact-one-change analysis ----

def outer_fields(data: bytes, artifact: str) -> dict:
    """Read the declared outer fields without validating nested content."""
    off = 0
    out = {}

    def rd(name):
        nonlocal off
        if off + 4 > len(data):
            raise ValueError("truncated " + name)
        n = struct.unpack(">I", data[off:off + 4])[0]
        start = off
        off += 4
        if off + n > len(data):
            raise ValueError("truncated " + name + " value")
        out[name] = data[off:off + n]
        out[name + "_span"] = (start, off + n)
        off += n

    rd("profile")
    rd("domain")
    rd("role_tag")
    rd("body")
    if artifact == "signed_envelope":
        rd("signature")
    out["trailing"] = data[off:]
    out["end"] = off
    return out


def changed_fields(parent: bytes, candidate: bytes, artifact: str) -> list[str]:
    a = outer_fields(parent, artifact)
    b = outer_fields(candidate, artifact)
    names = ["profile", "domain", "role_tag", "body"]
    if artifact == "signed_envelope":
        names.append("signature")
    names.append("trailing")
    return [n for n in names if a[n] != b[n]]


def apply_change(parent: bytes, artifact: str, change: dict) -> bytes:
    """Apply one declared outer-field change to a signed-body/envelope."""
    f = outer_fields(parent, artifact)
    profile, domain, tag, body = f["profile"], f["domain"], f["role_tag"], f["body"]
    sig = f.get("signature")
    trailing = f["trailing"]
    field = change.get("field")
    op = change.get("operation", change.get("op"))
    if op == "append_hex":
        return parent + bytes.fromhex(change["value_hex"])
    if field == "profile":
        profile = change["value"].encode("utf-8")
    elif field == "domain":
        domain = change["value"].encode("utf-8")
    elif field == "role_tag":
        tag = change["value"].encode("utf-8")
    elif field == "signature_hex":
        sig = bytes.fromhex(change["value"])
    elif field in ("bodyBytes", "body_hex"):
        body = bytes.fromhex(change["value_hex"]) if "value_hex" in change else change["bytes"]
    else:
        raise ValueError("unsupported change " + repr(change))
    out = s(profile.decode("utf-8")) + s(domain.decode("utf-8")) + s(tag.decode("utf-8")) + fld(body)
    if artifact == "signed_envelope":
        out += fld(sig)
    return out + trailing


# ---- independent parser with stated validation order ----

class Refuse(Exception):
    def __init__(self, code):
        self.code = code


class Reader:
    def __init__(self, data):
        self.d = data
        self.i = 0

    def take(self, n):
        if n < 0 or self.i + n > len(self.d):
            raise Refuse("REFUSE_TRUNCATED")
        b = self.d[self.i:self.i + n]
        self.i += n
        return b

    def int(self):
        v = struct.unpack(">I", self.take(4))[0]
        if v > 0x7FFFFFFF:
            raise Refuse("REFUSE_NONNEGATIVE")
        return v

    def long(self):
        v = struct.unpack(">Q", self.take(8))[0]
        if v > 0x7FFFFFFFFFFFFFFF:
            raise Refuse("REFUSE_NONNEGATIVE")
        return v

    def field(self):
        return self.take(self.int())

    def string(self):
        try:
            return self.field().decode("utf-8", "strict")
        except UnicodeDecodeError:
            raise Refuse("REFUSE_ENCODING")

    def finish(self):
        if self.i != len(self.d):
            raise Refuse("REFUSE_TRAILING")


UUID_RE = re.compile(r"^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$")
HEX64_RE = re.compile(r"^[0-9a-f]{64}$")
TEAM_RE = re.compile(r"^[A-Z0-9]{10}$")
SVC_RE = re.compile(r"^S-1-5-80(?:-[0-9]{1,10}){5}$")
SID_RE = re.compile(r"^S-1-[0-9]{1,15}(?:-[0-9]{1,10}){1,15}$")
SIGN_RE = re.compile(r"^[^\"\\\x00-\x1f\x7f]{1,255}$")
BUNDLE_RE = re.compile(r"^[A-Za-z0-9.-]{1,255}$")
GROUP_RE = re.compile(r"^([A-Za-z0-9]{10})\.([A-Za-z0-9.-]{1,255})$")
TAG_RE = re.compile(r"^[A-Z0-9_]{1,64}$")
RESERVED = {".", "..", "con", "prn", "aux", "nul"} | {f"com{i}" for i in range(1, 10)} | {f"lpt{i}" for i in range(1, 10)}
RESERVED_PREFIX = {r + "." for r in RESERVED if r not in (".", "..")}


def package_string(v, lo, hi):
    if not lo <= len(v) <= hi or not re.fullmatch(r"[A-Za-z0-9.-]+", v):
        return False
    lv = v.lower()
    if lv in RESERVED or lv.startswith("xn--") or ".xn--" in lv:
        return False
    if any(lv.startswith(p) for p in RESERVED_PREFIX):
        return False
    if lv.endswith("."):
        return False
    return True


def pfn_ok(v):
    if "_" not in v:
        return False
    name, pub = v.rsplit("_", 1)
    return package_string(name, 3, 50) and bool(re.fullmatch(r"[A-Za-z0-9]{13}", pub))


def aumid_ok(v):
    if "!" not in v:
        return False
    pfn, rel = v.split("!", 1)
    return pfn_ok(pfn) and package_string(rel, 1, 64) and 20 <= len(v) <= 129


def label_ok(v):
    return 1 <= len(v.encode("utf-8")) <= 640 and "\x00" not in v and all(
        unicodedata.category(c) not in ("Cc", "Cf") for c in v)


def parse_v2_target(data: bytes) -> str:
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
    if kind == "WINDOWS_PACKAGED_APP_V1":
        p, a = r.string(), r.string()
        if not pfn_ok(p) or not aumid_ok(a) or a.split("!", 1)[0].lower() != p.lower():
            raise Refuse("REFUSE_GRAMMAR")
    elif kind == "WINDOWS_SERVICE_V1":
        s1, s2 = r.string(), r.string()
        if not SVC_RE.fullmatch(s1) or not SID_RE.fullmatch(s2):
            raise Refuse("REFUSE_GRAMMAR")
    elif kind == "WINDOWS_PACKAGED_SERVICE_V1":
        p, a, s1, s2 = r.string(), r.string(), r.string(), r.string()
        if not pfn_ok(p) or not aumid_ok(a) or a.split("!", 1)[0].lower() != p.lower():
            raise Refuse("REFUSE_GRAMMAR")
        if not SVC_RE.fullmatch(s1) or not SID_RE.fullmatch(s2):
            raise Refuse("REFUSE_GRAMMAR")
    elif kind in ("MACOS_SERVICE_V1", "MACOS_UI_V1"):
        si, ti, dr = r.string(), r.string(), r.string()
        if not SIGN_RE.fullmatch(si) or not TEAM_RE.fullmatch(ti) or not HEX64_RE.fullmatch(dr):
            raise Refuse("REFUSE_GRAMMAR")
    else:
        b, g = r.string(), r.string()
        if (not BUNDLE_RE.fullmatch(b) or b.startswith(".") or b.endswith(".") or ".." in b):
            raise Refuse("REFUSE_GRAMMAR")
        m = GROUP_RE.fullmatch(g)
        if not m or m.group(2).lower() != b.lower() or "*" in g or g.startswith("group."):
            raise Refuse("REFUSE_GRAMMAR")
    r.finish()
    return kind


def parse_v2_prep(data: bytes) -> str:
    if len(data) > 65024:
        raise Refuse("REFUSE_OVERSIZE")
    r = Reader(data)
    if r.string() != PROFILE_V2:
        raise Refuse("REFUSE_PROFILE_UNSUPPORTED")
    if r.string() != DOM_V2["preparation"]:
        raise Refuse("REFUSE_DOMAIN")
    if r.int() != 2:
        raise Refuse("REFUSE_VERSION")
    if not UUID_RE.fullmatch(r.string()):
        raise Refuse("REFUSE_GRAMMAR")
    if not HEX64_RE.fullmatch(r.string()):
        raise Refuse("REFUSE_GRAMMAR")
    if not UUID_RE.fullmatch(r.string()):
        raise Refuse("REFUSE_GRAMMAR")
    if not HEX64_RE.fullmatch(r.string()):
        raise Refuse("REFUSE_GRAMMAR")
    if not UUID_RE.fullmatch(r.string()):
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
    parse_v2_target(r.field())
    if not label_ok(r.string()):
        raise Refuse("REFUSE_ENCODING")
    if r.string() != PURPOSE_V2:
        raise Refuse("REFUSE_GRAMMAR")
    r.finish()
    return "V2_PREP"


def parse_artifact(data: bytes, artifact: str, order: str = "outer_first") -> str:
    """order: outer_first (validate outer tags/sig/trailing, then nested Q)
    or nested_first (validate nested Q before outer role/sig/trailing checks).
    Profile and domain are always checked first because CONTRACT 10 names them."""
    if len(data) > 65536:
        raise Refuse("REFUSE_OVERSIZE")
    r = Reader(data)
    profile = r.string()
    if order == "grammar_first" and not all(32 <= ord(ch) < 127 for ch in profile):
        raise Refuse("REFUSE_ENCODING")
    if profile != PROFILE_V2:
        raise Refuse("REFUSE_PROFILE_UNSUPPORTED")
    if r.string() != DOM_V2["signing" if artifact == "signed_body" else "envelope"]:
        raise Refuse("REFUSE_DOMAIN")
    tag = r.string()
    body = r.field()
    if not body:
        raise Refuse("REFUSE_BODY_EMPTY")
    if len(body) > 65024:
        raise Refuse("REFUSE_OVERSIZE")
    if order == "grammar_first":
        try:
            nr = Reader(body)
            np = nr.string()
        except Refuse:
            pass
        else:
            if not all(32 <= ord(ch) < 127 for ch in np):
                raise Refuse("REFUSE_ENCODING")
    if order == "outer_first":
        if tag != ROLE_V2:
            raise Refuse("REFUSE_ROLE")
        sig = None
        if artifact == "signed_envelope":
            sig = r.field()
            if len(sig) != 64:
                raise Refuse("REFUSE_SIGNATURE_SHAPE")
        r.finish()
        parse_v2_prep(body)
    else:
        # profile, domain and role are validated first (CONTRACT 10 names them).
        # The nested Q is then parsed before the signature-shape and trailing-byte
        # checks, which CONTRACT 10 does not order relative to nested parsing.
        if tag != ROLE_V2:
            raise Refuse("REFUSE_ROLE")
        parse_v2_prep(body)
        if artifact == "signed_envelope":
            sig = r.field()
            if len(sig) != 64:
                raise Refuse("REFUSE_SIGNATURE_SHAPE")
        r.finish()
    return "PARSED_VALID_DATA"


def evaluate(data: bytes, artifact: str, order: str = "outer_first") -> str:
    try:
        parse_artifact(data, artifact, order)
        return "PARSED_VALID_DATA"
    except Refuse as e:
        return e.code


# ---------------------------------------------------------------------------
# Frozen erratum checks
# ---------------------------------------------------------------------------

def _load(path):
    with open(path, "rb") as f:
        return json.load(f)


def _read(path):
    with open(path, "rb") as f:
        return f.read()


def build_legacy_parts(v3):
    L = v3["legacy"]
    common = L["common"]
    auth = common["authority"]
    coords = common["coordinates"]
    c = {k: common[k] for k in ("installerRevision", "delegationRevision", "serial", "branchName", "protection", "preparationPurpose")}
    t = L["target"]
    target = s(t["applicationId"]) + i32(t["applicationUid"]) + s(t["apkSignerSha256"]) + s(t["androidIdCommitment"])
    body = s(auth["rootId"]) + s(auth["rootDocumentDigest"]) + s(auth["issuerId"])
    body += s(auth["delegationDigest"]) + s(auth["installerId"])
    body += i64(c["installerRevision"]) + i64(c["delegationRevision"])
    body += b"".join(s(coords[k]) for k in COORD)
    body += i64(c["serial"]) + fld(bytes.fromhex(auth["nonceHex"]))
    body += target + s(c["branchName"]) + i32(c["protection"]) + s(c["preparationPurpose"])
    record = frame(PROFILE_V1, DOM_V1["preparation"], body)
    signing = frame(PROFILE_V1, DOM_V1["signing"], i32(ROLE_V1) + fld(record))
    envelope = frame(PROFILE_V1, DOM_V1["envelope"], i32(ROLE_V1) + fld(record) + fld(bytes.fromhex(L["synthetic_signature_hex"])))
    return {"LEGACY-TARGET": target, "LEGACY-BODY": body, "LEGACY-RECORD": record,
            "LEGACY-SIGN": signing, "LEGACY-ENV": envelope}


def build_v2_parts(v3):
    C = v3["v2"]["common"]
    common = {k: C[k] for k in ("installerRevision", "delegationRevision", "serial", "branchName", "preparationPurpose")}
    auth = C["authority"]
    coords = C["coordinates"]
    targets = []
    for t in v3["v2"]["targets"]:
        targets.append((t["id"], t["kind"], t["identity"], build_target(t["kind"], t["identity"])))
    preps = []
    for p in v3["v2"]["preparations"]:
        preps.append((p["id"], p["kind"], p["identity"], build_v2_prep(p["kind"], p["identity"], common, auth, coords)))
    signing = []
    for x in v3["v2"]["signing"]:
        kind = x["kind"]
        ident = next(p[2] for p in preps if p[0] == "V2-PREP-" + x["id"][8:])
        sb = build_v2_sign(kind, ident, common, auth, coords)
        env = build_v2_env(kind, ident, common, auth, coords, v3["v2"]["synthetic_signature_hex"])
        signing.append((x["id"], kind, sb, env))
    return targets, preps, signing


def expected_for(v3, mid):
    for m in v3["mutations"]:
        if m["id"] == mid:
            return m
    raise KeyError(mid)


def artifact_of(parent_id):
    if parent_id.startswith("V2-BODY-"):
        return "signed_body"
    if parent_id.startswith("V2-ENV-"):
        return "signed_envelope"
    raise ValueError(parent_id)


def parent_bytes(E, parent_id, artifact=None):
    for section in ("signed_bodies", "signed_envelopes", "preparations"):
        for p in E["canonical_parents"][section]:
            if p["id"] == parent_id:
                return bytes.fromhex(p["bytes_hex"])
    for b in E["boundary_parents"]:
        if b["id"] == parent_id:
            if artifact == "signed_envelope":
                return bytes.fromhex(b["signed_envelope_bytes_hex"])
            return bytes.fromhex(b["signed_body_bytes_hex"])
    raise KeyError(parent_id)


def parent_meta(E, parent_id):
    for section in ("signed_bodies", "signed_envelopes", "preparations"):
        for p in E["canonical_parents"][section]:
            if p["id"] == parent_id:
                return p
    for b in E["boundary_parents"]:
        if b["id"] == parent_id:
            return b
    raise KeyError(parent_id)


def prep_for_parent(E, parent_id):
    for p in E["canonical_parents"]["signed_bodies"]:
        if p["id"] == parent_id:
            return next(x for x in E["canonical_parents"]["preparations"] if x["id"] == p["prep_id"])
    for p in E["canonical_parents"]["signed_envelopes"]:
        if p["id"] == parent_id:
            return next(x for x in E["canonical_parents"]["preparations"] if x["id"] == p["prep_id"])
    for b in E["boundary_parents"]:
        if b["id"] == parent_id:
            return b
    raise KeyError(parent_id)


def body_only_template(artifact, post, sig_hex):
    if artifact == "signed_body":
        return frame(PROFILE_V2, DOM_V2["signing"], s(ROLE_V2) + fld(post))
    return frame(PROFILE_V2, DOM_V2["envelope"], s(ROLE_V2) + fld(post) + fld(bytes.fromhex(sig_hex)))


def check_all(v3_dir, here, v1_dir, verbose=True):
    v3 = _load(os.path.join(v3_dir, "vectors.json"))
    v3f = _load(os.path.join(v3_dir, "fixtures.json"))
    v3man = _load(os.path.join(v3_dir, "manifest.json"))
    E = _load(os.path.join(here, "vectors.json"))
    P = _load(os.path.join(here, "pins.json"))
    n = 0

    def ck(cond, msg):
        nonlocal n
        n += 1
        if not cond:
            raise SystemExit("FAIL: " + msg)

    # v2 pins the complete rejected v1 packet; preservation is independent of v3.
    parent_pins = _load(os.path.join(here, "parent-pins.json"))
    ck(parent_pins["parent_design_id"] == "foundation-installed-application-identity-signing-errata-v1", "v1 parent design")
    ck(parent_pins["parent_manifest_sha256"] == sha(_read(os.path.join(v1_dir, "manifest.json"))), "v1 manifest pin")
    ck(len(parent_pins["files"]) == 9, "v1 nine file pins")
    ck({f["path"] for f in parent_pins["files"]} == {f for f in os.listdir(v1_dir) if os.path.isfile(os.path.join(v1_dir, f))}, "v1 exact file set")
    for f in parent_pins["files"]:
        raw = _read(os.path.join(v1_dir, f["path"]))
        ck(len(raw) == f["bytes"] and sha(raw) == f["sha256"], "v1 parent bytes " + f["path"])
    old_packet = _load(os.path.join(v1_dir, "vectors.json"))
    ck(E["schema_version"] == 2 and E["design_id"] == "foundation-installed-application-identity-signing-errata-v2", "v2 identity")
    # Only refusal-oracle metadata changes; independently designed bytes/operations persist.
    ck(E["canonical_parents"] == old_packet["canonical_parents"], "v1 canonical parents unchanged")
    ck(E["boundary_parents"] == old_packet["boundary_parents"], "v1 boundary parents unchanged")
    ck(E["v3_pin"] == old_packet["v3_pin"], "v1 v3 pins unchanged")
    v1_mutations = {m["id"]: m for m in old_packet["mutations"]}
    ck(set(v1_mutations) == {m["id"] for m in E["mutations"]}, "v1 stable mutation IDs")
    for m in E["mutations"]:
        original = v1_mutations[m["id"]]
        for field in ("disposition", "artifact", "parent", "parent_length", "parent_sha256", "change", "expected", "reason"):
            ck(m[field] == original[field], "v1 mutation field unchanged " + m["id"] + " " + field)
        for side in ("old", "new"):
            for field in ("bytes_hex", "length", "sha256"):
                ck(m[side][field] == original[side][field], "v1 mutation bytes unchanged " + m["id"] + " " + side + " " + field)
    v1_controls = {c["id"]: c for c in old_packet["controls"]}
    ck(set(v1_controls) == {c["id"] for c in E["controls"]}, "v1 stable control IDs")
    for c in E["controls"]:
        ck({k:v for k,v in c.items() if k not in ("codes", "accepted_codes")} == {k:v for k,v in v1_controls[c["id"]].items() if k != "codes"}, "v1 control bytes and semantics unchanged " + c["id"])
    orders = ("outer_first", "nested_first", "grammar_first")
    active_dual = historical_body_only = control_dual = 0
    for m in E["mutations"]:
        for side in ("old", "new"):
            actual = {order:evaluate(bytes.fromhex(m[side]["bytes_hex"]), m["artifact"], order) for order in orders}
            ck(m[side]["codes"] == actual, "complete code models " + m["id"] + " " + side)
        allowed = sorted(set(m["new"]["codes"].values()))
        ck(m["accepted_codes"] == allowed and all(c.startswith("REFUSE_") for c in allowed), "exact refusal-only accepted_codes " + m["id"])
        ck(m["expected"] in allowed, "v3 reference refusal retained " + m["id"])
        if len(allowed) == 2:
            active_dual += 1
            ck(m["id"].endswith("-BODYONLY") and set(allowed) == {"REFUSE_PROFILE_UNSUPPORTED", "REFUSE_ENCODING"}, "active body-only disjunction " + m["id"])
        if m["disposition"] == "CORRECTED":
            historical_body_only += 1
    for c in E["controls"]:
        actual = {order:evaluate(bytes.fromhex(c["bytes_hex"]), c["artifact"], order) for order in orders}
        ck(c["codes"] == actual, "complete control code models " + c["id"])
        allowed = sorted(set(actual.values()))
        ck(c["accepted_codes"] == allowed and c["expected"] in allowed and all(code.startswith("REFUSE_") for code in allowed), "exact control refusal-only oracle " + c["id"])
        if len(allowed) == 2:
            control_dual += 1
            ck(c["category"] == "body_only", "dual refusal is body-only control " + c["id"])
    ck(active_dual == 12 and control_dual == 2 and historical_body_only == 54, "separate active/historical grammar-first counts")
    ck(E["oracle_contract"] == {
        "active_input": "mutations[].new and controls[] only; old is historical diagnostic DATA",
        "acceptance": "returned refusal code MUST be in accepted_codes; expected preserves the v3 reference code and is not the sole oracle",
        "accepted_codes_derivation": "exact union of the three explicitly recorded code models for the active input",
        "all_codes_must_be_refusals": True,
        "historical_old_codes": "diagnostic model outputs only; not active acceptance or a required production validation order",
        "active_body_only_dual_refusal_rows": 12,
        "active_body_only_dual_refusal_controls": 2,
        "historical_body_only_corrected_rows": 54,
        "old_two_order_dependency_rows": 30,
    }, "explicit active oracle contract")

    # ---- v3 pin ----
    ck(E["v3_pin"]["manifest_sha256"] == _read(os.path.join(v3_dir, "manifest.sha256")).decode().split()[0],
       "v3 manifest.sha256 pin")
    ck(E["v3_pin"]["manifest_json_sha256"] == sha(_read(os.path.join(v3_dir, "manifest.json"))),
       "v3 manifest.json pin")
    ck(len(E["v3_pin"]["files"]) == 12, "v3 pin has 12 files")
    pinned = {f["path"] for f in E["v3_pin"]["files"]}
    actual = {f for f in os.listdir(v3_dir) if os.path.isfile(os.path.join(v3_dir, f))}
    ck(pinned == actual, "v3 pin file set matches proposal directory")
    for f in E["v3_pin"]["files"]:
        b = _read(os.path.join(v3_dir, f["path"]))
        ck(len(b) == f["bytes"], "v3 pin bytes " + f["path"])
        ck(sha(b) == f["sha256"], "v3 pin sha256 " + f["path"])
    for f in v3man["files"]:
        b = _read(os.path.join(v3_dir, f["path"]))
        ck(len(b) == f["bytes"] and sha(b) == f["sha256"], "v3 manifest file " + f["path"])
    ck(v3man["counts"]["canonical_vectors"] == 42, "v3 canonical count")
    ck(v3["ios"]["policy_decision"]["status"] == "PENDING_LEAD_OWNER_CONFIRMATION", "P1 still pending")
    ck(E["p1_status"] == "PENDING_LEAD_OWNER_CONFIRMATION", "erratum P1 pending")
    ck(E["runtime_status"] == "NOT_RUN" and E["execution"]["runtime"] == "NOT_RUN", "erratum runtime NOT RUN")
    ck(E["execution"]["signature_verification"] == "NOT_RUN", "erratum signature NOT RUN")

    # pins.json must agree with vectors.v3_pin
    ck(P["manifest_sha256"] == E["v3_pin"]["manifest_sha256"], "pins manifest hash")
    ck(P["manifest_json_sha256"] == E["v3_pin"]["manifest_json_sha256"], "pins manifest.json hash")
    ck(P["files"] == E["v3_pin"]["files"], "pins file list")

    # ---- canonical 42 ----
    legacy = build_legacy_parts(v3)
    for name, b in legacy.items():
        e = v3["legacy"]["expected"][name]
        ck(b.hex() == e["bytes_hex"] and len(b) == e["length"] and sha(b) == e["sha256"], "legacy canonical " + name)
    ck(len(legacy) == 5, "legacy canonical count")

    targets, preps, signing = build_v2_parts(v3)
    for tid, kind, ident, b in targets:
        e = next(t for t in v3["v2"]["targets"] if t["id"] == tid)["expected"]
        ck(b.hex() == e["bytes_hex"] and len(b) == e["length"] and sha(b) == e["sha256"], "v2 target " + tid)
    for pid, kind, ident, b in preps:
        e = next(p for p in v3["v2"]["preparations"] if p["id"] == pid)["expected"]
        ck(b.hex() == e["bytes_hex"] and len(b) == e["length"] and sha(b) == e["sha256"], "v2 prep " + pid)
    for sid, kind, sb, env in signing:
        x = next(s for s in v3["v2"]["signing"] if s["id"] == sid)
        ck(sb.hex() == x["signed_body"]["bytes_hex"] and len(sb) == x["signed_body"]["length"] and sha(sb) == x["signed_body"]["sha256"], "v2 signed body " + sid)
        ck(env.hex() == x["signed_envelope"]["bytes_hex"] and len(env) == x["signed_envelope"]["length"] and sha(env) == x["signed_envelope"]["sha256"], "v2 signed envelope " + sid)
    ck(len(targets) == 19 and len(preps) == 6 and len(signing) == 6, "v2 canonical counts")
    ck(5 + 19 + 6 + 6 + 6 == 42, "canonical 42 total")

    # erratum canonical parents equal the reconstruction
    pmap = {p["id"]: bytes.fromhex(p["bytes_hex"]) for p in E["canonical_parents"]["preparations"]}
    bmap = {p["id"]: bytes.fromhex(p["bytes_hex"]) for p in E["canonical_parents"]["signed_bodies"]}
    emap = {p["id"]: bytes.fromhex(p["bytes_hex"]) for p in E["canonical_parents"]["signed_envelopes"]}
    ck(len(pmap) == 6 and len(bmap) == 6 and len(emap) == 6, "erratum parent counts")
    for pid, kind, ident, b in preps:
        ck(pmap[pid] == b and sha(pmap[pid]) == sha(b), "erratum prep parent " + pid)
    for sid, kind, sb, env in signing:
        ck(bmap[sid] == sb and sha(bmap[sid]) == sha(sb), "erratum signed body parent " + sid)
        eid = "V2-ENV-" + sid[8:]
        ck(emap[eid] == env and sha(emap[eid]) == sha(env), "erratum signed envelope parent " + eid)

    # pins must agree with the reconstructed canonical and boundary parents
    for name, b in legacy.items():
        p = P["canonical_hashes"]["legacy"][name]
        ck(p["length"] == len(b) and p["sha256"] == sha(b), "pins legacy " + name)
    for tid, kind, ident, b in targets:
        p = P["canonical_hashes"]["targets"][tid]
        ck(p["length"] == len(b) and p["sha256"] == sha(b), "pins target " + tid)
    for pid, kind, ident, b in preps:
        p = P["canonical_hashes"]["preparations"][pid]
        ck(p["length"] == len(b) and p["sha256"] == sha(b), "pins prep " + pid)
    for sid, kind, sb, env in signing:
        p = P["canonical_hashes"]["signed_bodies"][sid]
        ck(p["length"] == len(sb) and p["sha256"] == sha(sb), "pins signed body " + sid)
        eid = "V2-ENV-" + sid[8:]
        p = P["canonical_hashes"]["signed_envelopes"][eid]
        ck(p["length"] == len(env) and p["sha256"] == sha(env), "pins signed envelope " + eid)
    for pb in P["boundary_parents"]:
        eb = next(x for x in E["boundary_parents"] if x["id"] == pb["id"])
        for label in ("prep", "signed_body", "signed_envelope"):
            ck(pb[label + "_length"] == eb[label + "_length"] and pb[label + "_sha256"] == eb[label + "_sha256"], "pins boundary " + pb["id"] + " " + label)

    # parent objects must be internally consistent
    for section in ("preparations", "signed_bodies", "signed_envelopes"):
        for p in E["canonical_parents"][section]:
            b = bytes.fromhex(p["bytes_hex"])
            ck(len(b) == p["length"] and sha(b) == p["sha256"], "parent self-consistency " + p["id"])
    for b in E["boundary_parents"]:
        for label in ("prep", "signed_body", "signed_envelope"):
            raw = bytes.fromhex(b[label + "_bytes_hex"])
            ck(len(raw) == b[label + "_length"] and sha(raw) == b[label + "_sha256"], "boundary parent self-consistency " + b["id"] + " " + label)

    # ---- mutations ----
    v3_signed = {m["id"]: m for m in v3["mutations"] if m.get("base", "").startswith(("V2-BODY-", "V2-ENV-"))}
    ck(len(v3_signed) == 78, "v3 signed mutation count")
    e_ids = [m["id"] for m in E["mutations"]]
    ck(len(e_ids) == len(set(e_ids)) == 78, "erratum mutation IDs")
    ck(set(e_ids) == set(v3_signed), "erratum covers every v3 signed mutation exactly once")
    ck(E["counts"]["mutations_total"] == 78, "erratum mutation count")
    ck(E["counts"]["corrected"] == 54 and E["counts"]["retained"] == 24, "erratum corrected/retained counts")

    ambiguous = 0
    for m in E["mutations"]:
        mid = m["id"]
        artifact = m["artifact"]
        ck(artifact == artifact_of(m["parent"]), "artifact matches parent " + mid)
        par = parent_bytes(E, m["parent"], artifact)
        ck(len(par) == m["parent_length"] and sha(par) == m["parent_sha256"], "parent pin " + mid)
        new = apply_change(par, artifact, m["change"])
        ck(new.hex() == m["new"]["bytes_hex"] and len(new) == m["new"]["length"] and sha(new) == m["new"]["sha256"], "new bytes " + mid)
        prep = prep_for_parent(E, m["parent"])
        post = post_framing_body(bytes.fromhex(prep["bytes_hex"])) if "bytes_hex" in prep else post_framing_body(bytes.fromhex(prep["prep_bytes_hex"]))
        sig_hex = v3["v2"]["synthetic_signature_hex"]
        old_parent = body_only_template(artifact, post, sig_hex)
        old = apply_change(old_parent, artifact, m["change"])
        ck(old.hex() == m["old"]["bytes_hex"] and len(old) == m["old"]["length"] and sha(old) == m["old"]["sha256"], "old bytes " + mid)
        v3m = v3_signed[mid]
        ck(len(old) == v3m["mutated_length"] and sha(old) == v3m["mutated_sha256"], "old matches v3 frozen " + mid)
        new_diffs = changed_fields(par, new, artifact)
        old_diffs = changed_fields(par, old, artifact)
        declared = m["change"].get("field", "trailing")
        if declared == "body_hex":
            declared = "body"
        elif declared == "signature_hex":
            declared = "signature"
        if m["disposition"] == "CORRECTED":
            ck(set(new_diffs) == {declared}, "corrected is one field " + mid + " " + repr(new_diffs))
            ck(set(old_diffs) == {"body", declared} and len(old_diffs) == 2, "old is two fields " + mid + " " + repr(old_diffs))
        else:
            ck(set(new_diffs) == {"body"} and old == new, "retained body-only " + mid + " " + repr(new_diffs))
        for order in ("outer_first", "nested_first"):
            got = evaluate(new, artifact, order)
            ck(got == m["expected"], "expected code " + mid + " " + order + " got " + got)
        # old-order ambiguity for the 54 corrected rows
        if m["disposition"] == "CORRECTED":
            old_outer = evaluate(old, artifact, "outer_first")
            old_nested = evaluate(old, artifact, "nested_first")
            if old_outer != old_nested:
                ambiguous += 1
        # body-only profile-precedence caveat
        if m["change"].get("field") == "body_hex" and m["change"].get("value_hex") == post.hex():
            got_grammar = evaluate(new, artifact, "grammar_first")
            ck(got_grammar == "REFUSE_ENCODING", "body-only grammar-first refusal " + mid + " got " + got_grammar)
    ck(ambiguous == 30, "old rows with code-order ambiguity (got %d)" % ambiguous)

    # ---- controls ----
    ctl_ids = [c["id"] for c in E["controls"]]
    ck(len(ctl_ids) == len(set(ctl_ids)) == 10, "control IDs")
    cats = {}
    for c in E["controls"]:
        cats[c["category"]] = cats.get(c["category"], 0) + 1
        par = parent_bytes(E, c["parent"], c["artifact"])
        ck(len(par) == c["parent_length"] and sha(par) == c["parent_sha256"], "control parent " + c["id"])
        new = apply_change(par, c["artifact"], c["change"])
        ck(new.hex() == c["bytes_hex"] and len(new) == c["length"] and sha(new) == c["sha256"], "control bytes " + c["id"])
        diffs = changed_fields(par, new, c["artifact"])
        declared = c["change"].get("field", "trailing")
        if declared == "body_hex":
            declared = "body"
        elif declared == "signature_hex":
            declared = "signature"
        ck(set(diffs) == {declared}, "control one field " + c["id"] + " " + repr(diffs))
        for order in ("outer_first", "nested_first"):
            got = evaluate(new, c["artifact"], order)
            ck(got == c["expected"], "control expected " + c["id"] + " " + order + " got " + got)
        if c["category"] == "body_only":
            prep = prep_for_parent(E, c["parent"])
            post = post_framing_body(bytes.fromhex(prep["prep_bytes_hex"]))
            ck(evaluate(new, c["artifact"], "grammar_first") == "REFUSE_ENCODING", "control body-only grammar-first " + c["id"])
    ck(cats == {"role": 2, "signature": 2, "trailing": 2, "empty": 2, "body_only": 2}, "control categories " + repr(cats))

    # ---- manifest (design files only) ----
    manifest_path = os.path.join(here, "manifest.json")
    if os.path.exists(manifest_path):
        man = _load(manifest_path)
        ck({f["path"] for f in man["files"]} == {"README.md", "cases.md", "corrections.md", "vectors.json", "pins.json", "validate.py", "parent-pins.json", "actual-static-result.json"} and len(man["files"]) == 8, "complete v2 content manifest")
        for f in man["files"]:
            b = _read(os.path.join(here, f["path"]))
            ck(len(b) == f["bytes"] and sha(b) == f["sha256"], "erratum manifest file " + f["path"])
        hp = os.path.join(here, "manifest.sha256")
        if os.path.exists(hp):
            ck(_read(hp).decode().split()[0] == sha(_read(manifest_path)), "erratum manifest.sha256")

    return {
        "checks": n,
        "v1_files_pinned": 9,
        "active_body_only_dual_refusal_rows": active_dual,
        "active_body_only_dual_refusal_controls": control_dual,
        "historical_body_only_corrected_rows": historical_body_only,
        "v3_files_pinned": 12,
        "canonical_vectors": 42,
        "canonical_parents": 18,
        "mutations": 78,
        "corrected": 54,
        "retained": 24,
        "old_rows_with_code_order_ambiguity": ambiguous,
        "controls": 10,
        "control_categories": cats,
        "runtime": "NOT_RUN",
        "native": "NOT_RUN",
        "signature_verification": "NOT_RUN",
        "p1": "PENDING_LEAD_OWNER_CONFIRMATION",
    }


def main():
    ap = argparse.ArgumentParser(description="Static check for the E3-008 signing errata.")
    ap.add_argument("--v3-dir", required=True, help="path to the preserved foundation-installed-application-identity-v3 proposal directory")
    ap.add_argument("--v1-dir", required=True, help="path to preserved signing errata v1 proposal")
    ap.add_argument("--json", action="store_true", help="print the result as JSON")
    args = ap.parse_args()
    here = os.path.dirname(os.path.abspath(__file__))
    result = check_all(args.v3_dir, here, args.v1_dir)
    if args.json:
        print(json.dumps(result, indent=2))
    else:
        print("PASS: E3-008 signing errata static design validation")
        for k, v in result.items():
            print(f"  {k}: {v}")
        print("  runtime/native/signature/trust verification: NOT RUN")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
