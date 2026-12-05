# Application LAN attachment — frozen clarification v1.1

Frozen `2026-11-04T01:09:07Z` before execution of the corrected variants. All cases remain `NOT RUN`.
This is a separately versioned requirements correction. Preserve the original v1 files
and any v1 result. Effective v1.1 comprises v1 `cases.md` and `fixtures.json`, replacing
only ALAN-C04 and ALAN-V03 as stated below; every other frozen expectation remains unchanged.
The existing fixtures retain their exact values. Their physical-kind entries now describe
native qualification data rather than a new common configuration API.

## ALAN-C04: failed original versus terminal cleanup

Requirement rationale: LAN §3 and selected-trust Existing-only native handoff require both
native originals before transfer fencing and selected-original reconstruction. LAN §§4–5
also require retained ownership, retirement/drain and actual cleanup before release.
Selected-trust explicitly says failed reads do not justify repair, repeated import/signing,
replacement acquisition or holder reset; it does not waive cleanup of a legitimately
retained resource. V1's absolute “No native fence/close caused by the failed transfer”
conflated successful transfer preparation with terminal retirement and was too broad.

Frozen actions use the same `client_read_refusals`, exact `target_a/action_a` and UI/discovery
symbols. After the failed read, repeat the selection and attempt a conflicting target/action.
In a separate variant, explicitly perform terminal fail-closed retirement/cleanup of the
legitimately retained source, including any such terminal cleanup already entered by that
owned failed lifetime. Hold actual target-close confirmation, then supply it.

Exact v1.1 expectations:

- Zero Client factory reconstruction, LAN opens, selected-trust/gateway/session/grant
  publication, import/sign/repair and replacement acquisition after missing/failed read.
  UI/discovery DATA and supplied pins never substitute for native evidence.
- Failed read is not permission to continue a transfer using incomplete originals. The same
  retained target/action and owner remain the only custody; repeated/conflicting requests
  cannot replace them or reset the failed lifetime.
- Terminal retirement may fence new work and close that exact owned source solely for
  cleanup. It must drain admitted work. No additional target is acquired and cleanup never
  becomes proof that reconstruction is permitted.
- Before actual close confirmation, `custody.release` count is 0, closed is not confirmed,
  and uncertainty remains retained/unavailable. For the exact-source cleanup variant there
  is one owned target-close operation; repeat cleanup cannot acquire another source or
  generate a second independent close. Confirmed cleanup permits that custody's release
  only; zero subsequent reconstruction/reopen/reset remains mandatory.
- If terminal cleanup has not been entered, no transfer-driven fencing/close may advance
  toward a replacement. A caller/button cancellation alone is not retirement or actual close.

This change permits necessary terminal resource disposal; it adds no successful trust or
reconstruction result. Actual native close remains ALAN-Q02/Q04 qualification.

## ALAN-V03: explicit selection versus physical qualification

Requirement rationale: LAN §1 requires an explicit eligible physical interface, forbids
inferred/VPN/cellular/loopback selection and delegates validation to official OrganizationLan
policy. A string such as “Wi-Fi” or an interface name does not establish native physical
eligibility. V1 fixture `kind` fields are synthetic descriptions, not an authorized new
common API or actual native facts.

Exact v1.1 common actions/expectations:

- Through the production application's existing selection/request boundary, omit the
  explicit physical-interface selection. Refuse with the original no-effects assertions.
  A numeric address cannot infer or fill the omitted selection.
- When a supported explicit selection can be represented, retain that exact choice before
  acquisition; duplicate requests reuse it and another choice refuses as ALAN-C06 specifies.
  Common string validation/retention is evidence only for explicit selection, never PASS
  evidence of actual physical eligibility.
- Use only existing public input/controlled-observation shapes. Do not introduce an enum,
  provider API, eligibility flag or test-only trust bypass to make the fixture executable.
  An unavailable common boundary is `NOT RUN`/`BLOCKED`, not invented validation evidence.

Move the physical Wi-Fi/Ethernet eligible and VPN/cellular/loopback/unqualified refusal
variants in `interface_variants` to ALAN-Q03 real native/actual-LAN qualification. There,
the selected interface's actual platform metadata and official policy must establish the
original unchanged outcome: eligible physical selection only; forbidden kinds refuse.
Those variants remain `NOT RUN` until real qualification, even if common name validation
passes. The missing-selection variant is the bounded common validation check.

## Freeze references and execution

| Unchanged base file | SHA-256 |
| --- | --- |
| `cases.md` v1 | `c72d0db75998bf286004452409133eeda68c8b10f389a346d2bcdeed69c2ee57` |
| `fixtures.json` v1 | `8ecb1ff1d1167c47dfc2da3dfcf884bf22a7937df9946d2e3d8f72b7d6ba9050` |

Record the effective specification as `application-lan-attachment-v1.1` plus this correction's
hash from `README-v1.1.md`. Separate execution records must identify corrected versus base
variants. A v1 result is retained; it is not silently relabeled v1.1. No execution, native
approval, signatures, actual LAN, persistence or owner acceptance is claimed by this correction.
