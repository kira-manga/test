# Configuration stale-original recovery test design

Version: `configuration-stale-original-clean-v1`. Scope: #35/#51,
`local.configuration.write` version 1.

The 17 public-handler groups contain 34 synthetic literal fixtures. Five separate
groups define native recovery, immutable-original custody and current-access
obligations. The semantic inputs, assertions and expected outputs are
`READY_FOR_FREEZE`; all execution is `NOT_RUN`. Production handler wiring and
authentic native-original custody are `UNBOUND`. No native refusal bytes, images,
hashes, sequence or epoch are supplied or implied.

Read [cases.md](cases.md) for actions and observable assertions and
[fixtures.json](fixtures.json) for each literal request, BEFORE definition,
storage/domain revisions, CAS expectation, canonical semantic result, resulting
target and exact resource set. Fixture decimal strings and `KIND:UUID` resource
labels are specification notation; existing public request/result codecs remain
unchanged. The result's `revision` is always the domain revision.

Requirements are
[the public contract](../../contracts/LOCAL-CONFIGURATION-STALE-ORIGINAL.md),
[the owner verification directive](../../requirements/OWNER-DEVICE-VERIFICATION.md)
and [the independent-design rules](../../AGENTS.md). Available original issue/gate
references in these assigned inputs are #35/#51. The table cites the contract's
observable sections rather than inventing other scenario identifiers.

Freeze this version before production wiring or execution. Record the tested
revision, platform/minimum OS, binding, evidence and actual outcome separately.
Specification corrections need a separately versioned requirements rationale
that retains the previous expectation. An unbound, unrun, blocked or failed case
cannot count as PASS.

Required non-device integration uses the real public command handler, Master
authority and genuine durable recovery, with synthetic local business data.
Emulator, simulator, physical-device and owner/peripheral runs remain a separate
testing campaign; platform/minimum OS are currently `UNBOUND`. Central
implementation and verification remain held. No owner decision is required to
freeze the specified semantic behavior. Remaining gaps concern production
bindings and authentic custody, including a genuine additional unsupported
refusal subtype if one is exercised.
