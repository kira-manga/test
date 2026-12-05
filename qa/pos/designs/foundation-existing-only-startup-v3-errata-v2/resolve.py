#!/usr/bin/env python3
"""E3-002 v3-errata-v2 static resolver.

Reads only the committed v3 base, v3-errata-v1 addendum, v3-errata-v2 addendum
and the repository's original-manifest hashes. It applies v1 then v2 overlays,
resolves every template/variant, rebuilds every launch-record vector, and checks
the complete inventory and custody contract. It does not execute the application,
Gradle, native code, a device, a service or a runtime test.

Run from the repository root:
    python3 qa/pos/designs/foundation-existing-only-startup-v3-errata-v2/resolve.py
"""
import copy
import hashlib
import json
import os
import re
import sys

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", "..", "..", ".."))
V3_DIR = os.path.join(ROOT, "qa/pos/designs/foundation-existing-only-startup-v3")
V1_DIR = os.path.join(ROOT, "qa/pos/designs/foundation-existing-only-startup-v3-errata-v1")
V2_DIR = os.path.join(ROOT, "qa/pos/designs/foundation-existing-only-startup-v3-errata-v2")

ERRORS = []
WARNINGS = []
CHECKS = []


def error(msg):
    ERRORS.append(msg)


def warn(msg):
    WARNINGS.append(msg)


def check(cond, msg):
    if cond:
        CHECKS.append(msg)
    else:
        error(msg)
    return cond


def strict_load(path):
    def hook(pairs):
        d = {}
        for k, v in pairs:
            if k in d:
                raise ValueError("duplicate JSON key %r in %s" % (k, path))
            d[k] = v
        return d
    with open(path, "r", encoding="utf-8") as f:
        return json.load(f, object_pairs_hook=hook)


def sha_bytes(b):
    return hashlib.sha256(b).hexdigest()


def file_pin(path):
    b = open(path, "rb").read()
    return len(b), sha_bytes(b)


def verify_pin(path, pin, label):
    n, h = file_pin(path)
    check(n == pin["bytes"] and h == pin["sha256"],
          "%s pin %s bytes=%d sha256=%s" % (label, os.path.basename(path), n, h))


def ptr_parts(ptr):
    if ptr == "":
        return []
    if not ptr.startswith("/"):
        raise ValueError("bad pointer %r" % ptr)
    return [p.replace("~1", "/").replace("~0", "~") for p in ptr[1:].split("/")]


def get(doc, ptr):
    cur = doc
    for p in ptr_parts(ptr):
        cur = cur[int(p)] if isinstance(cur, list) else cur[p]
    return cur


def exists(doc, ptr):
    try:
        get(doc, ptr)
        return True
    except Exception:
        return False


def set_value(doc, ptr, value):
    parts = ptr_parts(ptr)
    cur = doc
    for p in parts[:-1]:
        cur = cur[int(p)] if isinstance(cur, list) else cur[p]
    last = parts[-1]
    if isinstance(cur, list):
        cur[int(last)] = value
    else:
        cur[last] = value


def add_value(doc, ptr, value):
    parts = ptr_parts(ptr)
    cur = doc
    for p in parts[:-1]:
        cur = cur[int(p)] if isinstance(cur, list) else cur[p]
    last = parts[-1]
    if isinstance(cur, list):
        if last == "-":
            cur.append(value)
        else:
            cur.insert(int(last), value)
    else:
        if last in cur:
            raise ValueError("add target exists: " + ptr)
        cur[last] = value


def remove_value(doc, ptr):
    parts = ptr_parts(ptr)
    cur = doc
    for p in parts[:-1]:
        cur = cur[int(p)] if isinstance(cur, list) else cur[p]
    last = parts[-1]
    if isinstance(cur, list):
        cur.pop(int(last))
    else:
        del cur[last]


def apply_overlay(doc, overlay, label):
    ops = overlay["patch"]["ops"]
    allowed = set(overlay["patch"]["allowed_operations"])
    for i, op in enumerate(ops):
        o, p = op["op"], op["path"]
        if o not in allowed:
            raise ValueError("%s op %d forbidden operation %s" % (label, i, o))
        if o == "test":
            try:
                actual = get(doc, p)
            except Exception as exc:
                raise ValueError("%s op %d test path error at %s: %r" % (label, i, p, exc))
            if actual != op["value"]:
                raise ValueError("%s op %d test failed at %s" % (label, i, p))
        elif o == "replace":
            if not exists(doc, p):
                raise ValueError("%s op %d replace missing at %s" % (label, i, p))
            if i == 0 or ops[i - 1].get("op") != "test" or ops[i - 1].get("path") != p:
                raise ValueError("%s op %d replace lacks immediate test at %s" % (label, i, p))
            set_value(doc, p, op["value"])
        elif o == "add":
            add_value(doc, p, op["value"])
        elif o == "remove":
            if not exists(doc, p):
                raise ValueError("%s op %d remove missing at %s" % (label, i, p))
            if i == 0 or ops[i - 1].get("op") != "test" or ops[i - 1].get("path") != p:
                raise ValueError("%s op %d remove lacks immediate test at %s" % (label, i, p))
            remove_value(doc, p)
    return doc


# ------------------------------------------------------------------ load
v3 = strict_load(os.path.join(V3_DIR, "fixtures.json"))
v1_overlay = strict_load(os.path.join(V1_DIR, "overlay.json"))
v1_inventory = strict_load(os.path.join(V1_DIR, "inventory.json"))
v2_overlay = strict_load(os.path.join(V2_DIR, "overlay-v2.json"))
v2_inventory = strict_load(os.path.join(V2_DIR, "inventory-v2.json"))

# ------------------------------------------------------------------ pins
for f, pin in v2_overlay["base"]["v3"]["files"].items():
    verify_pin(os.path.join(V3_DIR, f), pin, "v3")
for f, pin in v2_overlay["base"]["v1"]["files"].items():
    verify_pin(os.path.join(V1_DIR, f), pin, "v1")
check(v2_overlay["base"]["v3"]["commit"] == "83dba361fc492de3f28c4c1334fde8a29ae73f91",
      "v3 base commit pinned")
check(v2_overlay["base"]["v1"]["commit"] == "3ac3a0cdebb5d4be93bf0d6f15bb9f447261284b",
      "v1 base commit pinned")
check(v1_inventory["case_count"] == 40 and v1_inventory["variant_count"] == 162,
      "v1 inventory is 40 cases / 162 variants")
if "v2_overlay" in v2_inventory.get("base", {}):
    verify_pin(os.path.join(V2_DIR, "overlay-v2.json"), v2_inventory["base"]["v2_overlay"], "v2")

# ------------------------------------------------------------------ apply
v1_effective = apply_overlay(copy.deepcopy(v3), v1_overlay, "v1")
effective = apply_overlay(copy.deepcopy(v1_effective), v2_overlay, "v2")
check(len(v1_overlay["patch"]["ops"]) == 119, "v1 overlay has 119 operations")
check(len(v2_overlay["patch"]["ops"]) == 172, "v2 overlay has 172 operations")

# ------------------------------------------------------------------ basic metadata
check(effective["case_count"] == 41 and effective["variant_count"] == 168,
      "effective fixture counts are 41 cases / 168 variants")
check(len(effective["cases"]) == 41, "effective cases list has 41 entries")
variant_total = sum(len(c["variants"]) for c in effective["cases"])
check(variant_total == 168, "effective variants total 168")
check(effective["status"] == "NOT RUN", "effective fixtures status NOT RUN")

case_ids = [c["case_id"] for c in effective["cases"]]
variant_ids = [v["variant_id"] for c in effective["cases"] for v in c["variants"]]
check(len(case_ids) == len(set(case_ids)), "no duplicate case IDs")
check(len(variant_ids) == len(set(variant_ids)), "no duplicate variant IDs")

# ------------------------------------------------------------------ immutable inputs
check(effective["launch_record"] == v3["launch_record"],
      "launch_record vectors/builders unchanged by v1+v2 overlays")
check(effective["coordinates"] == v3["coordinates"],
      "coordinates unchanged by v1+v2 overlays")
check(effective["coordinate_order"] == v3["coordinate_order"],
      "coordinate order unchanged by v1+v2 overlays")

# ------------------------------------------------------------------ records
CANON_ENTRIES = effective["coordinates"]["canonical"]
FOREIGN_ENTRIES = effective["coordinates"]["foreign"]
CANON = [e["uuid"] for e in CANON_ENTRIES]
FOREIGN = [e["uuid"] for e in FOREIGN_ENTRIES]
HEADER = effective["launch_record"]["header"]
UUID_RE = re.compile(r"^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$")
check(len(CANON) == 12 and len(FOREIGN) == 12, "12 canonical and 12 foreign coordinates")
check([e["index"] for e in CANON_ENTRIES] == list(range(12)) and
      [e["index"] for e in FOREIGN_ENTRIES] == list(range(12)),
      "coordinate entry indexes 0..11")
check([e["name"] for e in CANON_ENTRIES] == effective["coordinate_order"] and
      [e["name"] for e in FOREIGN_ENTRIES] == effective["coordinate_order"],
      "coordinate entry names follow the D3 order")
check(all(UUID_RE.match(u) for u in CANON + FOREIGN), "all coordinates canonical lowercase UUID shape")
check(len(set(CANON)) == 12 and len(set(FOREIGN)) == 12, "canonical and foreign coordinates distinct within each set")
check(not (set(CANON) & set(FOREIGN)), "canonical and foreign coordinate sets disjoint")
check(len(effective["coordinate_order"]) == 12, "coordinate order has 12 entries")


def run_bytes(source, replace_index=None):
    coords = list(CANON if source == "canonical" else FOREIGN)
    if replace_index is not None:
        coords[replace_index] = FOREIGN[replace_index]
    return (HEADER + "\nRUN\n" + "".join(u + "\n" for u in coords)).encode("utf-8")


def build_vector(vid, cache):
    if vid in cache:
        return cache[vid]
    vec = next(v for v in effective["launch_record"]["vectors"] if v["id"] == vid)
    b = vec["builder"]
    kind = b["kind"]
    if kind == "run":
        data = run_bytes(b["coordinate_source"], b.get("replace_index"))
    elif kind == "stop":
        data = effective["launch_record"]["stop_literal"].encode("utf-8")
    elif kind == "literal_utf8":
        data = b["text"].encode("utf-8")
    elif kind == "literal_hex":
        data = bytes.fromhex(b["hex"])
    elif kind in ("absent", "read_throw"):
        data = None
    elif kind == "prepend_hex":
        data = bytes.fromhex(b["hex"]) + build_vector(b["base"], cache)
    elif kind == "replace_text":
        base = build_vector(b["base"], cache)
        find = b["find"].encode("utf-8")
        repl = b["replace"].encode("utf-8")
        count = base.count(find)
        if b["occurrence"] == "first":
            if count != 1:
                raise ValueError("replace_text first requires exactly one occurrence in %s" % vid)
            data = base.replace(find, repl, 1)
        elif b["occurrence"] == "all":
            data = base.replace(find, repl)
        else:
            raise ValueError("bad occurrence in %s" % vid)
    elif kind == "remove_text":
        base = build_vector(b["base"], cache)
        find = b["find"].encode("utf-8")
        if base.count(find) != b["expected_count"]:
            raise ValueError("remove_text count mismatch in %s" % vid)
        data = base.replace(find, b"")
    elif kind == "truncate_bytes":
        data = build_vector(b["base"], cache)[:b["length"]]
    elif kind == "append_utf8":
        data = build_vector(b["base"], cache) + b["text"].encode("utf-8")
    elif kind == "insert_hex_at":
        base = build_vector(b["base"], cache)
        data = base[:b["index"]] + bytes.fromhex(b["hex"]) + base[b["index"]:]
    elif kind == "replace_byte_at":
        base = build_vector(b["base"], cache)
        data = base[:b["index"]] + bytes.fromhex(b["hex"]) + base[b["index"] + 1:]
    else:
        raise ValueError("unknown builder kind %s in %s" % (kind, vid))
    cache[vid] = data
    return data


cache = {}
class_counts = {}
for vec in effective["launch_record"]["vectors"]:
    vid = vec["id"]
    data = build_vector(vid, cache)
    if data is None:
        check(vec["byte_length"] is None and vec["sha256"] is None,
              "%s has no bytes and no hash" % vid)
    else:
        check(len(data) == vec["byte_length"],
              "%s byte length %d" % (vid, len(data)))
        check(sha_bytes(data) == vec["sha256"],
              "%s sha256 matches" % vid)
        if vec["classification"] == "RUN":
            check(len(data) == 478, "%s RUN is 478 bytes" % vid)
            check(data.startswith((HEADER + "\nRUN\n").encode("utf-8")), "%s RUN header" % vid)
            check(data.endswith(b"\n"), "%s RUN final LF" % vid)
            check(data.count(b"\n") == 14, "%s RUN has header+RUN+12 lines" % vid)
        if vec["classification"] == "STOP":
            check(len(data) == 35 and data == effective["launch_record"]["stop_literal"].encode("utf-8"),
                  "%s STOP is exact 35-byte literal" % vid)
        if vec["classification"] != "UNRESOLVED" or vid != "REC-OVERSIZE":
            check(len(data) <= 1024, "%s <=1024 bytes" % vid)
    class_counts[vec["classification"]] = class_counts.get(vec["classification"], 0) + 1
check(len(effective["launch_record"]["vectors"]) == 34, "34 launch-record vectors")
check(class_counts == {"RUN": 14, "STOP": 1, "ABSENT": 1, "READ_ERROR": 1, "UNRESOLVED": 17},
      "record classification counts 14/1/1/1/17")

# one-position RUN deltas
run_foreign = [v for v in effective["launch_record"]["vectors"]
               if v["id"].startswith("REC-RUN-FOREIGN-") and v["id"] != "REC-RUN-FOREIGN-ALL"]
check(len(run_foreign) == 12, "12 one-position RUN foreign records")
for vec in run_foreign:
    b = vec["builder"]
    idx = b["replace_index"]
    coords = list(CANON)
    coords[idx] = FOREIGN[idx]
    diffs = [i for i, (a, c) in enumerate(zip(coords, CANON)) if a != c]
    check(diffs == [idx], "%s differs at exactly index %d" % (vec["id"], idx))

# target/binding one-position deltas
target_deltas = 0
for name, prof in effective["profiles"]["targets"].items():
    coords = prof.get("coordinates")
    if not coords or "replace_index" not in coords:
        continue
    idx = coords["replace_index"]
    check(coords["source"] == "canonical" and coords["replacement_source"] == "foreign",
          "%s target coordinate source/replacement" % name)
    check(0 <= idx < 12, "%s target replace index in range" % name)
    target_deltas += 1
check(target_deltas == 12, "12 one-position target mismatches")
binding_deltas = 0
for name, prof in effective["profiles"]["bindings"].items():
    if "foreign_index" not in prof:
        continue
    idx = prof["foreign_index"]
    check(prof["binding_source"] == "canonical_with_foreign_at", "%s binding source" % name)
    check(0 <= idx < 12, "%s binding foreign index in range" % name)
    binding_deltas += 1
check(binding_deltas == 12, "12 one-position binding changes")

# ------------------------------------------------------------------ scene resolution
required = set(effective["scene_resolution"]["required_keys"])
check("race" in required and "expected" in required, "required scene keys include race/expected")
check("race_semantics" in effective["scene_resolution"], "multi-stage race semantics present")


def effective_scene(case, variant):
    if variant["base"] not in effective["templates"]:
        raise ValueError("unknown template %s" % variant["base"])
    scene = copy.deepcopy(effective["templates"][variant["base"]])
    for k, v in variant.get("set", {}).items():
        if k not in scene:
            raise ValueError("unknown scene key %s in %s" % (k, variant["variant_id"]))
        scene[k] = v
    if set(scene.keys()) != required:
        raise ValueError("scene key set mismatch in %s: %s" % (variant["variant_id"], sorted(set(scene) ^ required)))
    if scene["expected"] != variant["expected"]:
        raise ValueError("expected mismatch in %s" % variant["variant_id"])
    return scene


def ref_exists(kind, name):
    if name in ("NONE", "NOT_APPLICABLE", "RECORD_ACTUAL", "FIRST_ENTERED", "RECORD-ACTUAL"):
        return True
    return name in effective[kind]


def validate_race(race, vid):
    if race is None:
        return
    if not isinstance(race, dict):
        raise ValueError("race not object in %s" % vid)
    if "stages" in race:
        stages = race["stages"]
        if not isinstance(stages, list) or not stages:
            raise ValueError("empty stages in %s" % vid)
        for stage in stages:
            if set(stage.keys()) != {"hold", "release"} and set(stage.keys()) != {"hold", "on_enter", "release"}:
                raise ValueError("bad stage keys in %s" % vid)
            if stage["hold"] not in effective["gates"] or stage["release"] not in effective["gates"]:
                raise ValueError("stage gate unresolved in %s" % vid)
            for ev in stage.get("on_enter", []):
                if ev not in effective["events"]:
                    raise ValueError("stage event unresolved in %s" % vid)
        return
    if "hold" in race:
        if race["hold"] not in effective["gates"] or race["release"] not in effective["gates"]:
            raise ValueError("race gate unresolved in %s" % vid)
        for ev in race.get("on_enter", []):
            if ev not in effective["events"]:
                raise ValueError("race event unresolved in %s" % vid)
        return
    for key in ("after_settle", "after_closed", "after_outcome"):
        if key in race:
            for ev in race[key]:
                if ev not in effective["events"]:
                    raise ValueError("race event unresolved in %s" % vid)
            return
    raise ValueError("unrecognized race shape in %s" % vid)


scene_cache = {}
for case in effective["cases"]:
    for variant in case["variants"]:
        scene = effective_scene(case, variant)
        scene_cache[variant["variant_id"]] = scene
        validate_race(scene["race"], variant["variant_id"])
        for key, kind in [
            ("record", "launch_record"),
            ("target", "profiles"),
            ("binding", "profiles"),
            ("master", "profiles"),
            ("setup", "profiles"),
            ("client", "profiles"),
            ("retirement", "profiles"),
            ("withdraw", "profiles"),
            ("close_target", "profiles"),
            ("close_master", "profiles"),
            ("close_client", "profiles"),
            ("first_close", "profiles"),
            ("presentation", "profiles"),
        ]:
            if key == "record":
                if scene[key] not in [v["id"] for v in effective["launch_record"]["vectors"]]:
                    raise ValueError("record unresolved in %s" % variant["variant_id"])
            elif scene[key] not in ("NONE", "NOT_APPLICABLE", "RECORD_ACTUAL", "FIRST_ENTERED", "RECORD-ACTUAL"):
                # profile references are checked against their named profile maps below
                pass
        # explicit profile references
        for key, group in [
            ("target", "targets"), ("binding", "bindings"), ("master", "masters"),
            ("setup", "setups"), ("client", "clients"), ("retirement", "retirements"),
            ("withdraw", "withdraws"), ("close_target", "closes"), ("close_master", "closes"),
            ("close_client", "closes"), ("first_close", "closes"), ("presentation", "presentations"),
        ]:
            val = scene[key]
            if val in ("NONE", "NOT_APPLICABLE", "RECORD_ACTUAL", "FIRST_ENTERED", "RECORD-ACTUAL"):
                continue
            if val not in effective["profiles"][group]:
                raise ValueError("profile %s unresolved in %s" % (val, variant["variant_id"]))
        if scene["close_expectation"] not in effective["expected_classes"] and scene["close_expectation"] not in (
            "NOT_REQUESTED", "ALL_CONFIRMED", "UNRESOLVED",
            "CONDITIONAL_ALL_CONFIRMED_OR_UNRESOLVED",
        ):
            raise ValueError("close_expectation unresolved in %s" % variant["variant_id"])
        if scene["expected"] not in effective["expected_classes"]:
            raise ValueError("expected class unresolved in %s" % variant["variant_id"])
        if scene["settlement"] not in (
            "STARTUP-POSITIVE-REQUIRED",
            "STARTUP-POSITIVE-REQUIRED+RETIREMENT-DEFERRED",
        ):
            raise ValueError("settlement unresolved in %s" % variant["variant_id"])
        if scene["drain"] not in ("NOT_APPLICABLE", "STARTUP-WORK-DRAIN-REQUIRED"):
            raise ValueError("drain unresolved in %s" % variant["variant_id"])
        if scene["denials"] not in ("NOT_APPLICABLE", "RECORD-ACTUAL"):
            raise ValueError("denials unresolved in %s" % variant["variant_id"])

# ------------------------------------------------------------------ custody contract
custody = effective["custody_semantics"]
check(set(custody["template_custody"].keys()) == set(effective["templates"].keys()),
      "every template has a custody class")
for name in effective["templates"]:
    check(custody["template_custody"][name] in custody["classes"],
          "template %s custody class exists" % name)

ROLE_MASTER = "MASTER_NATIVE_TARGET_STALE"
ROLE_TARGET = "TARGET_NATIVE_PRE_TRANSFER"
ROLE_INDET = "TARGET_CUSTODY_INDETERMINATE"
ROLE_NO_TARGET = "NO_TARGET"
ROLE_NO_OWNER = "NO_NATIVE_OWNER"

OPTIONAL_CLOSE_PROFILES = {"CLOSE-TARGET-OPTIONAL-UNIT", "CLOSE-TARGET-OPTIONAL-THROW"}

closed = []
unresolved = []
pre_transfer_pending_confirm = []
pre_transfer_pending_throw = []
pre_transfer_immediate_throw = []
post_master_confirm = []
post_master_pending_confirm = []
post_master_pending_false = []
post_master_throw = []
post_master_pending_throw = []
indeterminate_variants = []
target_only_pre_transfer_closed = []
transferred_reference_variants = []
optional_indeterminate_close = []

for case in effective["cases"]:
    for variant in case["variants"]:
        vid = variant["variant_id"]
        scene = scene_cache[vid]
        role = custody["template_custody"][variant["base"]]
        master_prof = effective["profiles"]["masters"].get(scene["master"], {})
        target_prof = effective["profiles"]["targets"].get(scene["target"], {})
        close_target = effective["profiles"]["closes"].get(scene["close_target"], {})
        close_master = effective["profiles"]["closes"].get(scene["close_master"], {})

        if role == ROLE_MASTER:
            check(master_prof.get("result") == "opened",
                  "%s Master-native scene has Opened master" % vid)
            check(scene["close_target"] == "CLOSE-NONE",
                  "%s post-transfer scene has no target close obligation" % vid)
            transferred_reference_variants.append(vid)
        if role == ROLE_INDET:
            check(master_prof.get("result") in ("unresolved", "throw"),
                  "%s indeterminate scene has Unresolved/throw openMaster" % vid)
            check(scene["close_master"] == "CLOSE-NONE",
                  "%s indeterminate scene has no Master close" % vid)
            check(scene["close_target"] == "CLOSE-NONE" or
                  scene["close_target"] in OPTIONAL_CLOSE_PROFILES,
                  "%s indeterminate scene has no required target close" % vid)
            if scene["close_target"] in OPTIONAL_CLOSE_PROFILES:
                check(close_target.get("optional") is True,
                      "%s optional target close is marked optional" % vid)
                optional_indeterminate_close.append(vid)
            check(scene["expected"] != "RETIRED_CLOSED",
                  "%s indeterminate scene never expects CLOSED" % vid)
        if role == ROLE_TARGET:
            check(scene["close_master"] == "CLOSE-NONE",
                  "%s target-native scene has no Master close" % vid)
        if role == ROLE_NO_TARGET:
            check(target_prof.get("result") in ("unresolved", "throw"),
                  "%s no-target scene has target failure" % vid)
            check(scene["close_target"] == "CLOSE-NONE",
                  "%s no-target scene has no target close" % vid)
        if role == ROLE_NO_OWNER:
            check(scene["target"] == "NONE" and scene["close_target"] == "CLOSE-NONE",
                  "%s no-native-owner scene has no target close" % vid)

        if scene["expected"] == "RETIRED_CLOSED":
            closed.append(vid)
            check(scene["close_expectation"] == "ALL_CONFIRMED",
                  "%s CLOSED uses ALL_CONFIRMED" % vid)
            if role == ROLE_MASTER:
                check(close_master.get("outcome") in ("CONFIRM", "HELD_THEN_CONFIRM"),
                      "%s post-transfer CLOSED has Master confirm" % vid)
                check(scene["close_target"] == "CLOSE-NONE",
                      "%s post-transfer CLOSED has no target close obligation" % vid)
            elif role == ROLE_TARGET:
                check(close_target.get("outcome") in ("CONFIRM", "HELD_THEN_CONFIRM"),
                      "%s pre-transfer CLOSED has target confirm" % vid)
                check(scene["close_master"] == "CLOSE-NONE",
                      "%s pre-transfer CLOSED has no Master close" % vid)
            else:
                error("%s CLOSED has unsupported custody role %s" % (vid, role))
        if scene["expected"] == "RETIRED_UNRESOLVED":
            unresolved.append(vid)
            check(scene["close_expectation"] == "UNRESOLVED",
                  "%s unresolved uses UNRESOLVED" % vid)

        if role == ROLE_TARGET and scene["expected"].startswith("RETIRED_"):
            if close_target.get("outcome") == "HELD_THEN_CONFIRM":
                pre_transfer_pending_confirm.append(vid)
            if close_target.get("outcome") == "HELD_THEN_THROW":
                pre_transfer_pending_throw.append(vid)
            if close_target.get("outcome") == "THROW":
                pre_transfer_immediate_throw.append(vid)
        if role == ROLE_MASTER:
            outcome = close_master.get("outcome")
            if outcome == "CONFIRM":
                post_master_confirm.append(vid)
            elif outcome == "HELD_THEN_CONFIRM":
                post_master_pending_confirm.append(vid)
            elif outcome == "HELD_THEN_FALSE":
                post_master_pending_false.append(vid)
            elif outcome == "THROW":
                post_master_throw.append(vid)
            elif outcome == "HELD_THEN_THROW":
                post_master_pending_throw.append(vid)
        if role == ROLE_INDET:
            indeterminate_variants.append(vid)
        if role == ROLE_TARGET and scene["close_master"] == "CLOSE-NONE" and scene["expected"] == "RETIRED_CLOSED":
            target_only_pre_transfer_closed.append(vid)

check(len(pre_transfer_pending_confirm) >= 2,
      "pre-transfer target pending confirm coverage exists: %s" % pre_transfer_pending_confirm)
check(len(pre_transfer_pending_throw) >= 2,
      "pre-transfer target pending throw coverage exists: %s" % pre_transfer_pending_throw)
check(len(pre_transfer_immediate_throw) >= 2,
      "pre-transfer target immediate throw coverage exists: %s" % pre_transfer_immediate_throw)
check(len(post_master_pending_confirm) >= 1,
      "post-transfer Master pending confirm coverage exists: %s" % post_master_pending_confirm)
check(len(post_master_pending_false) >= 1,
      "post-transfer Master pending false coverage exists: %s" % post_master_pending_false)
check(len(post_master_throw) >= 1,
      "post-transfer Master throw coverage exists: %s" % post_master_throw)
check(len(post_master_pending_throw) >= 1,
      "post-transfer Master pending throw coverage exists: %s" % post_master_pending_throw)
check(len(indeterminate_variants) >= 3,
      "Master-Unresolved indeterminate coverage exists: %s" % indeterminate_variants)
check(len(target_only_pre_transfer_closed) >= 2,
      "target-only pre-transfer all-confirm coverage exists: %s" % target_only_pre_transfer_closed)
check(len(transferred_reference_variants) == 84,
      "84 post-transfer target references are accounted as TRANSFERRED")
check(optional_indeterminate_close == [
      "E3V3-D8-06.V01-TARGET-CLOSE-UNIT",
      "E3V3-D8-06.V02-TARGET-CLOSE-THROW",
      ], "only D8-06 V01/V02 use optional indeterminate target close scripts")
check("E3V3-D8-06.V01-TARGET-CLOSE-UNIT" in indeterminate_variants and
      "E3V3-D8-06.V02-TARGET-CLOSE-THROW" in indeterminate_variants and
      "E3V3-D8-06.V03-TARGET-CLOSE-NOT-ENTERED" in indeterminate_variants,
      "D8-06 covers Unresolved optional Unit, optional throw and no-close core")
check(scene_cache["E3V3-D8-06.V03-TARGET-CLOSE-NOT-ENTERED"]["close_target"] == "CLOSE-NONE",
      "D8-06 V03 does not require a target close")
check("E3V3-D8-05.V05-TARGET-ONLY-ALL-CONFIRM" in target_only_pre_transfer_closed and
      "E3V3-D8-03.V01-TARGET-PENDING-CONFIRM" in target_only_pre_transfer_closed,
      "D8-05 V05 and D8-03 V01 are pre-transfer target-only positive constructions")
check("E3V3-D7-07.V04-LATE-TARGET-PENDING-CONFIRM" in pre_transfer_pending_confirm and
      "E3V3-D8-03.V01-TARGET-PENDING-CONFIRM" in pre_transfer_pending_confirm,
      "pre-transfer target pending confirm coverage includes D7-07 V04 and D8-03 V01")
check("E3V3-D7-07.V05-LATE-TARGET-PENDING-THROW" in pre_transfer_pending_throw and
      "E3V3-D8-03.V04-TARGET-PENDING-THROW" in pre_transfer_pending_throw,
      "pre-transfer target pending throw coverage includes D7-07 V05 and D8-03 V04")
check("E3V3-D7-07.V02-LATE-TARGET-CLOSE-THROW" in pre_transfer_immediate_throw and
      "E3V3-D8-03.V07-TARGET-THROW-IMMEDIATE" in pre_transfer_immediate_throw and
      "E3V3-D8-05.V02-TARGET-THROW-ANY-ORDER" in pre_transfer_immediate_throw,
      "pre-transfer target immediate throw coverage includes D7-07 V02, D8-03 V07 and D8-05 V02")
check("E3V3-D8-03.V10-MASTER-PENDING-THROW" in post_master_pending_throw,
      "D8-03 V10 is the post-transfer Master pending throw")

# no T-RETIRE-TARGET-ONLY variant may expect CLOSED
for case in effective["cases"]:
    for variant in case["variants"]:
        if variant["base"] == "T-RETIRE-TARGET-ONLY":
            check(variant["expected"] == "RETIRED_UNRESOLVED",
                  "%s T-RETIRE-TARGET-ONLY expects UNRESOLVED" % variant["variant_id"])

# first-close eligibility
first_rule = effective["close_semantics"]["first_close"].lower()
check("transferred target" in first_rule and "does not satisfy" in first_rule,
      "first-close rule excludes transferred target references")
check("not eligible" in first_rule and "not required" in first_rule,
      "first-close rule states the transferred reference is not required")
for cid in ["CLOSE-FIRST-ENTERED-HELD-CONFIRM", "CLOSE-FIRST-ENTERED-HELD-THROW"]:
    check("eligible_owners" in effective["profiles"]["closes"][cid],
          "%s declares eligible owners" % cid)
    check("transferred target" in effective["profiles"]["closes"][cid]["eligible_owners"].lower(),
          "%s excludes transferred target references" % cid)

# close-profile owner identity
for case in effective["cases"]:
    for variant in case["variants"]:
        scene = scene_cache[variant["variant_id"]]
        for key, expected_owner in [("close_target", "target"), ("close_master", "master"),
                                    ("close_client", "client"), ("first_close", "FIRST_ENTERED")]:
            name = scene[key]
            prof = effective["profiles"]["closes"].get(name)
            if not prof or prof.get("owner") is None:
                continue
            check(prof["owner"] == expected_owner,
                  "%s %s profile owner %s" % (variant["variant_id"], key, expected_owner))

# specific positive constructions
for vid in ["E3V3-D7-07.V01-LATE-TARGET-CONFIRM", "E3V3-D7-07.V03-LATE-TARGET-DRAIN-INGRESS",
            "E3V3-D8-03.V01-TARGET-PENDING-CONFIRM",
            "E3V3-D8-05.V05-TARGET-ONLY-ALL-CONFIRM"]:
    scene = scene_cache[vid]
    check(scene["close_master"] == "CLOSE-NONE", "%s has no Master close" % vid)
    check(scene["close_target"] in ("CLOSE-TARGET-CONFIRM", "CLOSE-TARGET-HELD-CONFIRM"),
          "%s has target confirm" % vid)
    race = scene["race"]
    if race and "hold" in race:
        check(race["hold"] == "G-TARGET" and "EV-REQUEST-RETIREMENT" in race.get("on_enter", []),
              "%s retirement requested at G-TARGET" % vid)
    elif race and "stages" in race:
        check(race["stages"][0]["hold"] == "G-TARGET" and
              "EV-REQUEST-RETIREMENT" in race["stages"][0].get("on_enter", []),
              "%s retirement requested at G-TARGET stage" % vid)
    else:
        error("%s lacks G-TARGET retirement construction" % vid)

for vid in ["E3V3-D7-07.V04-LATE-TARGET-PENDING-CONFIRM",
            "E3V3-D7-07.V05-LATE-TARGET-PENDING-THROW",
            "E3V3-D8-03.V01-TARGET-PENDING-CONFIRM",
            "E3V3-D8-03.V04-TARGET-PENDING-THROW"]:
    race = scene_cache[vid]["race"]
    check(race and "stages" in race and len(race["stages"]) == 2,
          "%s uses two-stage race" % vid)
    check(race["stages"][0]["hold"] == "G-TARGET" and
          "EV-REQUEST-RETIREMENT" in race["stages"][0].get("on_enter", []),
          "%s first stage retires at G-TARGET" % vid)
    check(race["stages"][1]["hold"] == "G-CLOSE-TARGET" and
          race["stages"][1]["release"] == "G-CLOSE-TARGET",
          "%s second stage holds target close" % vid)

for vid in ["E3V3-D8-06.V01-TARGET-CLOSE-UNIT", "E3V3-D8-06.V02-TARGET-CLOSE-THROW"]:
    scene = scene_cache[vid]
    check(scene["close_master"] == "CLOSE-NONE" and scene["close_client"] == "CLOSE-NONE",
          "%s has no Master/Client close" % vid)
    check(scene["expected"] == "RETIRED_UNRESOLVED",
          "%s is unresolved" % vid)
    check(scene["close_target"] in OPTIONAL_CLOSE_PROFILES,
          "%s uses an optional target close profile" % vid)
    check(effective["profiles"]["closes"][scene["close_target"]].get("optional") is True,
          "%s optional target close profile is marked optional" % vid)

d806_core = scene_cache["E3V3-D8-06.V03-TARGET-CLOSE-NOT-ENTERED"]
check(d806_core["close_target"] == "CLOSE-NONE" and d806_core["expected"] == "RETIRED_UNRESOLVED",
      "D8-06 V03 is the no-close unresolved core")

# overall closed rule and related text
check("actual current resource owner" in effective["close_semantics"]["overall_closed_rule"],
      "overall CLOSED rule names actual current resource owners")
check("TRANSFERRED" in effective["close_semantics"]["overall_closed_rule"],
      "overall CLOSED rule includes transfer accounting")
check("no separate close obligation" in effective["close_semantics"]["stale_handle_rule"],
      "transferred reference has no separate close obligation")
check("can confirm or prevent overall CLOSED" in effective["close_semantics"]["stale_handle_rule"],
      "transferred reference optional close cannot confirm or prevent CLOSED")
check("TRANSFERRED" in effective["close_semantics"]["inherited_phrase_rule"] and
      "no separate close obligation" in effective["close_semantics"]["inherited_phrase_rule"] and
      "optional diagnostic" in effective["close_semantics"]["inherited_phrase_rule"],
      "inherited acquired-owner phrases are mapped to current owners and transfer accounting")
check("no target close entry is required" in effective["close_semantics"]["indeterminate_rule"].lower(),
      "indeterminate rule does not require a target close")
check("NOT EXERCISED" in effective["close_semantics"]["indeterminate_rule"],
      "indeterminate rule distinguishes missing optional hook")
check("target-only" in custody["target_only_closed_rule"].lower(),
      "target-only CLOSED rule present")
check("no target close entry is required" in custody["target_only_closed_rule"].lower(),
      "target-only rule does not require a target close after Unresolved")
check(set(custody["reference_dispositions"].keys()) == {
      "NATIVE_OWNER", "TRANSFERRED", "HELD_TRANSFER_UNKNOWN", "NO_HANDLE"},
      "custody reference dispositions are complete")
check("TRANSFERRED" in custody["classes"]["MASTER_NATIVE_TARGET_STALE"],
      "post-transfer class describes TRANSFERRED accounting")
check("HELD_TRANSFER_UNKNOWN" in custody["classes"]["TARGET_CUSTODY_INDETERMINATE"],
      "indeterminate class describes HELD_TRANSFER_UNKNOWN")

# expected class notes
for cls in ["RETIRED_CLOSED", "RETIRED_UNRESOLVED", "MASTER_HELD", "TARGET_FAILED",
            "CLIENT_HELD", "RETIRED_DEFENSE_CONDITIONAL"]:
    note = effective["expected_classes"][cls].lower()
    check("transferred" in note or "held_transfer_unknown" in note or
          "indeterminate" in note or "no native" in note or "native owner" in note,
          "%s expected-class note is custody-qualified" % cls)

# ------------------------------------------------------------------ presentation / C9 / profiles
pres = effective["profiles"]["presentations"]
check(pres["VIEW-RUN-PROTECTED"]["locked"] is True and
      pres["VIEW-RUN-PROTECTED"]["localClientConnected"] is False,
      "RUN-protected presentation locked/disconnected")
check(pres["VIEW-RUN-PUBLISHED"]["locked"] is True and
      pres["VIEW-RUN-PUBLISHED"]["localClientConnected"] is True,
      "RUN-published presentation locked/connected")
check(pres["VIEW-RETIRED"]["localClientConnected"] is False and
      pres["VIEW-RETIRED"]["privateContent"] == "none" and
      pres["VIEW-RETIRED"]["employeeSessionCalls"] == 0 and
      pres["VIEW-RETIRED"]["privateUnlockCalls"] == 0 and
      pres["VIEW-RETIRED"]["secretMaterialExposure"] == "none",
      "retired presentation disconnected/private-cleared")
check(pres["VIEW-INITIAL-NO-OWNER"]["routeSelection"] is True and
      pres["VIEW-INITIAL-NO-OWNER"]["locked"] is False and
      pres["VIEW-INITIAL-NO-OWNER"]["localClientConnected"] is False,
      "initial presentation route selection/locked=false/disconnected")

retired_withdraw = {"WD-NOT-REQUIRED", "WD-MATCHING-OWNER", "WD-HELD-CONFIRM", "WD-HELD-THROW"}
for case in effective["cases"]:
    for variant in case["variants"]:
        scene = scene_cache[variant["variant_id"]]
        check(scene["withdraw"] not in retired_withdraw,
              "%s uses no retired withdraw profile" % variant["variant_id"])
        if scene["withdraw"] == "WD-FORBIDDEN":
            check(variant["base"] == "T-ENTRY" and scene["record"] != "REC-RUN-CANONICAL",
                  "%s WD-FORBIDDEN only on non-RUN T-ENTRY" % variant["variant_id"])

# C9 four combinations
c9 = {
    "SET-VALID": "E3V3-D4-03.V01-DEFINITION-PRESENT-RECEIPT-PRESENT",
    "SET-DEF-NULL-RECEIPT-PRESENT": "E3V3-D4-03.V02-DEFINITION-NULL-RECEIPT-PRESENT",
    "SET-RECEIPT-NULL": "E3V3-D4-03.V03-DEFINITION-PRESENT-RECEIPT-NULL",
    "SET-BOTH-NULL": "E3V3-D4-03.V04-DEFINITION-NULL-RECEIPT-NULL",
}
for setup, vid in c9.items():
    scene = scene_cache[vid]
    check(scene["setup"] == setup and scene["expected"] == "PUBLISHED",
          "%s C9 setup %s publishes" % (vid, setup))
check(scene_cache["E3V3-D4-04.V01-SETUP-THROW"]["expected"] == "MASTER_HELD",
      "C9 thrown setup read remains held")

# ------------------------------------------------------------------ inventory consistency
check(v2_inventory["case_count"] == 41 and v2_inventory["variant_count"] == 168,
      "v2 inventory counts 41/168")
check(v2_inventory["status"] == "NOT RUN", "v2 inventory status NOT RUN")
inv_rows = []
for c in v2_inventory["cases"]:
    for row in c["variants"]:
        inv_rows.append((c["case_id"], row))
check(len(inv_rows) == 168, "inventory has 168 variant rows")
inv_ids = [row[0] for _, row in inv_rows]
check(len(inv_ids) == len(set(inv_ids)), "inventory variant IDs unique")
check(set(inv_ids) == set(variant_ids), "inventory IDs equal effective variant IDs")
for case in effective["cases"]:
    for variant in case["variants"]:
        vid = variant["variant_id"]
        row = next(r for _, r in inv_rows if r[0] == vid)
        scene = scene_cache[vid]
        role = custody["template_custody"][variant["base"]]
        expected_row = [
            vid, variant["base"], role, scene["withdraw"], scene["presentation"],
            scene["close_expectation"], scene["expected"], "NOT RUN",
        ]
        check(row[:8] == expected_row, "inventory row matches effective scene %s" % vid)

# counts
def count(rows, idx):
    d = {}
    for r in rows:
        d[r[idx]] = d.get(r[idx], 0) + 1
    return d

inv_expected = count([r for _, r in inv_rows], 6)
inv_withdraw = count([r for _, r in inv_rows], 3)
inv_pres = count([r for _, r in inv_rows], 4)
inv_close = count([r for _, r in inv_rows], 5)
inv_custody = count([r for _, r in inv_rows], 2)
check(v2_inventory["counts"]["expected_classes"] == inv_expected,
      "inventory expected-class counts match rows")
check(v2_inventory["counts"]["withdraw_profiles"] == inv_withdraw,
      "inventory withdraw counts match rows")
check(v2_inventory["counts"]["presentation_profiles"] == inv_pres,
      "inventory presentation counts match rows")
check(v2_inventory["counts"]["close_expectations"] == inv_close,
      "inventory close-expectation counts match rows")
check(v2_inventory["counts"]["custody_classes"] == inv_custody,
      "inventory custody counts match rows")
inv_records = {}
for _, r in inv_rows:
    rec = scene_cache[r[0]]["record"]
    inv_records[rec] = inv_records.get(rec, 0) + 1
check(v2_inventory["counts"]["records"] == inv_records,
      "inventory record counts match effective scenes")
check(sum(inv_expected.values()) == 168, "expected-class counts total 168")

# exact expected distribution
check(inv_expected == {
    "CLIENT_HELD": 3, "MASTER_HELD": 44, "NO_ACQUISITION": 28, "PUBLISHED": 12,
    "RETIRED_CLOSED": 24, "RETIRED_DEFENSE_CONDITIONAL": 2,
    "RETIRED_UNRESOLVED": 22, "STALE_REJECTED": 12, "TARGET_FAILED": 7,
    "TARGET_HELD_MISMATCH": 14,
}, "expected-class distribution is the adjudicated distribution")
check(inv_withdraw == {"WD-CONDITIONAL": 134, "WD-DEFENSIVE-THROW": 2,
                       "WD-FORBIDDEN": 28, "WD-THROW": 4},
      "withdraw distribution is the adjudicated distribution")
check(inv_pres == {"VIEW-DEFENSE-CONDITIONAL": 2, "VIEW-INITIAL-NO-OWNER": 28,
                   "VIEW-RETIRED": 24, "VIEW-RUN-PROTECTED": 80,
                   "VIEW-RUN-PUBLISHED": 12, "VIEW-UI-CLEARED-CLOSE-UNCONFIRMED": 18,
                   "VIEW-UI-CLEARED-WITHDRAW-UNCONFIRMED": 4},
      "presentation distribution is the adjudicated distribution")
check(inv_close == {"ALL_CONFIRMED": 24, "CONDITIONAL_ALL_CONFIRMED_OR_UNRESOLVED": 2,
                    "NOT_REQUESTED": 120, "UNRESOLVED": 22},
      "close-expectation distribution is the adjudicated distribution")
check(inv_custody == {"MASTER_NATIVE_TARGET_STALE": 84, "NO_NATIVE_OWNER": 28,
                      "NO_TARGET": 7, "TARGET_CUSTODY_INDETERMINATE": 8,
                      "TARGET_NATIVE_PRE_TRANSFER": 41},
      "custody distribution is the adjudicated distribution")

# all statuses NOT RUN
for _, r in inv_rows:
    check(r[7] == "NOT RUN", "inventory row NOT RUN %s" % r[0])

# custody coverage lists
pre_transfer_target = [
    vid for vid in variant_ids
    if custody["template_custody"][
        next(v["base"] for c in effective["cases"] for v in c["variants"] if v["variant_id"] == vid)
    ] == ROLE_TARGET and scene_cache[vid]["expected"].startswith("RETIRED_")
]
post_transfer_master = [
    vid for vid in variant_ids
    if custody["template_custody"][
        next(v["base"] for c in effective["cases"] for v in c["variants"] if v["variant_id"] == vid)
    ] == ROLE_MASTER and scene_cache[vid]["close_master"] != "CLOSE-NONE"
]
transferred_reference = [
    vid for vid in variant_ids
    if custody["template_custody"][
        next(v["base"] for c in effective["cases"] for v in c["variants"] if v["variant_id"] == vid)
    ] == ROLE_MASTER
]
stale_target_close = [
    vid for vid in variant_ids
    if custody["template_custody"][
        next(v["base"] for c in effective["cases"] for v in c["variants"] if v["variant_id"] == vid)
    ] == ROLE_MASTER and scene_cache[vid]["close_target"] != "CLOSE-NONE"
]
optional_indet = [
    vid for vid in variant_ids
    if custody["template_custody"][
        next(v["base"] for c in effective["cases"] for v in c["variants"] if v["variant_id"] == vid)
    ] == ROLE_INDET and scene_cache[vid]["close_target"] in OPTIONAL_CLOSE_PROFILES
]
check(v2_inventory["custody_coverage"]["pre_transfer_target_native"] ==
      sorted(pre_transfer_target), "inventory pre-transfer target coverage list matches")
check(v2_inventory["custody_coverage"]["target_custody_indeterminate"] ==
      sorted(indeterminate_variants), "inventory indeterminate coverage list matches")
check(v2_inventory["custody_coverage"]["target_only_all_confirm_pre_transfer"] ==
      sorted(target_only_pre_transfer_closed), "inventory target-only coverage list matches")
check(sorted(v2_inventory["custody_coverage"]["transferred_target_reference_accounted"]) ==
      sorted(transferred_reference), "inventory TRANSFERRED reference coverage list matches")
check(v2_inventory["custody_coverage"]["stale_target_handle_close"] == [],
      "inventory requires no stale target close")
check(sorted(stale_target_close) == [], "no post-transfer variant has a target close obligation")
check(sorted(v2_inventory["custody_coverage"]["optional_indeterminate_target_close"]) ==
      sorted(optional_indet), "inventory optional indeterminate target close list matches")
check(sorted(v2_inventory["custody_coverage"]["post_transfer_master_native"]) ==
      sorted(post_transfer_master), "inventory post-transfer Master coverage list matches")
check(set(v2_inventory["conditional_coverage"].keys()) == {
      "OPTIONAL-INDETERMINATE-TARGET-CLOSE", "WD-DEFENSIVE-THROW"},
      "inventory conditional coverage names both optional hooks")
check(v2_inventory["conditional_coverage"]["OPTIONAL-INDETERMINATE-TARGET-CLOSE"]["selecting_variants"] ==
      sorted(optional_indet), "inventory optional target close selectors match")

# ------------------------------------------------------------------ forbidden effects
fe = effective["forbidden_effects"]
fe_ids = {x["id"] for x in fe}
for required_fe in [
    "FE-PREPARATION-TARGET", "FE-COMPANY-PROVISIONING", "FE-INSTALLATION",
    "FE-SETUP-DEFINITION-CREATION", "FE-ACKNOWLEDGEMENT", "FE-ENROLLMENT",
    "FE-PENDING-WRITE-RECOVERY", "FE-KEY-GENERATION", "FE-EMPLOYEE-LOGIN",
    "FE-HINT-WRITE", "FE-SECOND-ACQUISITION", "FE-PUBLISH-AFTER-RETIREMENT",
    "FE-DUPLICATE-CLOSE-ATTEMPT", "FE-UNCERTAIN-CLOSE-RETRY", "FE-REPLACEMENT",
]:
    check(required_fe in fe_ids, "forbidden effect %s present" % required_fe)

# ------------------------------------------------------------------ output
print("E3-002 v3-errata-v2 static resolver")
print("v3 pins: 5/5; v1 pins: 5/5")
print("v1 overlay ops: 119; v2 overlay ops: 172")
print("records: 34 (RUN/STOP/ABSENT/READ_ERROR/UNRESOLVED = 14/1/1/1/17)")
print("coordinates: 12 canonical + 12 foreign; 12 RUN, 12 target, 12 binding one-position deltas")
print("cases=%d variants=%d templates=%d" % (
    len(effective["cases"]), variant_total, len(effective["templates"])))
print("expected classes:", json.dumps(inv_expected, sort_keys=True))
print("withdraw profiles:", json.dumps(inv_withdraw, sort_keys=True))
print("presentation profiles:", json.dumps(inv_pres, sort_keys=True))
print("close expectations:", json.dumps(inv_close, sort_keys=True))
print("custody classes:", json.dumps(inv_custody, sort_keys=True))
print("pre-transfer target pending confirm:", len(pre_transfer_pending_confirm))
print("pre-transfer target pending throw:", len(pre_transfer_pending_throw))
print("pre-transfer target immediate throw:", len(pre_transfer_immediate_throw))
print("post-transfer Master pending confirm:", len(post_master_pending_confirm))
print("post-transfer Master pending false:", len(post_master_pending_false))
print("post-transfer Master throw:", len(post_master_throw))
print("post-transfer Master pending throw:", len(post_master_pending_throw))
print("Master-Unresolved indeterminate:", len(indeterminate_variants))
print("target-only pre-transfer CLOSED:", len(target_only_pre_transfer_closed))
print("transferred target reference accounted:", len(transferred_reference_variants))
print("optional indeterminate target close:", len(optional_indeterminate_close))
print("required stale target close: 0")
print("checks passed:", len(CHECKS))
print("ERRORS=%d WARNINGS=%d" % (len(ERRORS), len(WARNINGS)))
if WARNINGS:
    for w in WARNINGS:
        print("WARNING:", w)
if ERRORS:
    for e in ERRORS:
        print("ERROR:", e)
    sys.exit(1)
