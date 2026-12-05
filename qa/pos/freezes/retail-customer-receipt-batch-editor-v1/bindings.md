# Concrete execution bindings — v1.1

Every binding is **UNBOUND**. This register states required observable seams;
it does not invent class names, runner commands, source locations or a test API.
Logical expected inputs/results are fixed by cases.md and fixtures.json.

| Binding | Cases | Required concrete target/evidence | Status |
| --- | --- | --- | --- |
| B-SHARED | 001,003–015 | Actual shared application open/stage/review/recovery port; controlled original/head/current-owner/command hints; capture operation count, all fields and query purposes | UNBOUND |
| B-RESULT | 014 | Shared committed-result presentation/event-navigation boundary and public canonical committed code literal; typed version1 documented result/envelope construction | UNBOUND |
| B-JOURNAL | 002,016,020,022,023 | Real protected initiating journal; durable original operation/body/actor before submit; fresh-process inspection and interruption points | UNBOUND |
| B-NATIVE | 002,007 temporal variants,016–022,024 | Actual production Master transaction/services and each production native SQLite driver; independent fresh-connection event/head/result/audit/outbox/business reads | UNBOUND |
| B-RPC | 002,007 temporal variants,016–022,024 | Genuinely admitted Client/Master local RPC with actual current identity/session/device/policy/owner checks; supported protected same-device adapter is a separate execution | UNBOUND |
| B-CLOCK | 007,016,018,019 | Declared authoritative commit-time control/observation; deterministic CAS/permission/fault barriers, never wall-clock sleeps as race evidence | UNBOUND |
| B-SINGLE | 013 | Established version1 single-form wrapper/adapter and unchanged logical field/recovery mapping | UNBOUND |
| B-CODEC | 021 | Version1 request byte limit accounting and stored aggregate byte accounting, concrete production codec, valid reachable limit candidates, canonical body comparison boundary | UNBOUND |
| B-RESTORE | 022 | Supported consistent local backup/restore and native journal recovery with recorded checkpoint coverage, fresh admitted identity and no authority resurrection | UNBOUND |
| B-APP | 023 | Installed shared app on each required platform, real journal/Master, semantic UI actions and independent durable effects | UNBOUND |
| B-RETURN | 024 | Existing authorized production return path or independent provisioned durable entitlement transition, with exact original evidence retained | UNBOUND |

Cases001 and003–015 provide focused input/presentation oracles; case007's real
temporal variants are separate. Controlled-port observations cannot establish
the whole cases002/016–024. In particular, a
controlled captured request proves only what the shared boundary emitted; it
does not prove that the production initiating journal persisted it or that the
Master currently authorized and committed it.

For each real execution bind a named OS/device, architecture, native driver,
Master/client role, admitted connection, synthetic seed, network/fault profile,
tested revision and independent durable read path. Run required variants under
healthy LAN with WAN unavailable and with no standby. Actual iPhone/iPad device
qualification stays separate from simulator/shared-test evidence. Central-only
services remain deferred rather than being substituted.

All primary quantity values and state-vector values are literal exact strings.
Serialized application wrappers, quantity/unit type adapters and versioned body
comparisons must preserve those values. Directory recipes expand deterministically
to the stated canonical lower-case UUID IDs and exact original quantities.
Executors must retain the proposed/frozen case version while wiring those seams.

The public contracts specify capacity constants8192 request bytes and65536
aggregate bytes but not the codec/accounting boundary. Do not invent an allowed
padding field, normalize an oversized request into an accepted smaller request
without a specified boundary, or change expected limits to fit the codec.
If a semantically valid exact-size candidate is unreachable, record that fact
and the remaining bound-verification obligation without claiming a pass.

I2.expected.originalRequest selects the normalized staged business-command
observables. Operation and original actor remain protected initiating metadata.
Concrete encoding remains UNBOUND; recovery compares the original saved request
without adding result, review or durable-observation fields to its body.

Bind I2.expected.committedResult as the documented typed result: actual sale,
original event operation, new head revision, original observed time/Cairo and
recordedAt. The application wrapper and concrete field mapping remain UNBOUND.
I2.expected.stagedReview belongs to the all-row staged review.
I2.expected.protectedEvent and I2.expected.postCommit belong to protected
event/head reads and fresh durable observations. Counts, cumulative/remaining
quantities, business vectors and event quantities are not required fields of
the committed result.

At the event cap, retained evidence is inspected using the authorized latest
locator and explicitly known original operation IDs. No event-roster endpoint
or unrestricted event listing is introduced by the retention oracle.

The literal receipt committed code and exact refusal-family mapping must come
from the public result contract or a separate behavior-only clarification.
Generic COMMITTED status alone cannot satisfy RCBE-014. No refusal precedence
is invented for an input containing several independent violations.
