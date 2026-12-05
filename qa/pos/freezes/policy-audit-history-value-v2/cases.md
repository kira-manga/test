# Cases v2

All cases and variants: **NOT RUN**. Review/freeze is pending.
A1–A7 resolve in [README.md](README.md); [fixtures.json](fixtures.json) fixes every
original field and mutation. No policy-collection or complete-history DATA case
is introduced.

## PAHV-V2-DATA-01 — separately restored complete values match the original literal

**Layer/profile:** bounded DATA, L0/L1 codec/value comparison; no network or native
history. Record applicable shared targets at execution; native platforms remain
unqualified.  
**Anchors:** A1 Complete immutable audit content; A2 Protected record
compatibility; A3 §§2.1–2.2, 3, 10; A4 §3 and Q-DB-02.

1. Materialize synthetic E0 from every fixed `originalEvent` field and prepare
   C0 with the existing qualified public canonical event codec.
2. Separately restore/decode C0 into a new event value. Also independently
   materialize the same E0 values; do not reuse the original object as the match
   input. Observe all fields and compare each with the fixed fixture.
3. Match both independently allocated/restored complete values against C0 and
   serialize the restored value using the same existing canonical contract.

**Exact expected result:** both complete values match C0. Allocation or
deserialization cannot change the answer. Every scope component, event request
ID, kind `POLICY_ACTIVATED`, target employee, explicit null operator/session,
account revision `9007199254740993`, exact boot/elapsed pair, fixed digest and
immutable event revision `0` is unchanged. Canonical readback is exactly C0;
JSON integer values remain decimal strings. No current policy, later event or
fabricated employee/head session is substituted.

**Prerequisites:** supported canonical writer/restorer/literal comparison and
complete-field observation bindings. No native proof is expected from this case.

## PAHV-V2-DATA-02 — refuse field, original-binding and canonical mismatches

**Layer/profile:** bounded DATA, L0/L1 strict decoding and complete-value/literal
comparison; no network/native effects.  
**Anchors:** A1 Complete immutable audit content; A2 Protected record
compatibility; A3 §§2.1–2.2, 5.2, 10; A4 Q-SEC-07.

1. For every `fieldVariants` entry, begin with a fresh E0 and change exactly the
   stated field. Restore/observe the candidate through the supported boundary and
   compare it with unchanged C0. Null kind and nonzero event revision deliberately
   test malformed candidates; no alternate valid kind is invented.
2. For every `literalVariants` entry, start with a fresh C0. Apply only the
   fixed mutation and compare separately restored unchanged E0 with that original
   literal. Profile/field-token mutations use the documented existing framing;
   changed or noncanonical bytes are not normalized before validation.
3. Supply the fixed non-event value at the applicable public value/reader boundary.
   Afterwards observe original E0, C0 and prior restored values again.

**Exact expected result:** every field variant fails to match the complete
original: all three scope IDs, request ID, kind, target, each attribution field,
account revision, each timestamp component, digest and event revision participate.
Every changed-original/profile, omitted-null, noncanonical-zero, appended-byte
and truncated-literal variant is refused as the original. A non-event is also
refused. Public decoding/validation refusal or false match is acceptable; no
candidate is accepted as the complete original. Runtime status/exception codes
are not assigned. E0, C0 and prior restored values remain unchanged; comparisons
produce zero approval/session/activation effects.

**Prerequisites:** exact existing canonical framing and supported malformed-input
bindings. Any unwired assertion remains NOT RUN. Native protected-record
substitution, chronological history and recovery are separate unrun obligations.
