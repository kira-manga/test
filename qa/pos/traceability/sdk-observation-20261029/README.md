# SDK dependency observation — 29 October 2026

**Tooling increment reviewed; synthetic checks have three failures. #48 stays open.**
[Exact source, frozen selections and outcomes](EVIDENCE.json).

## Implemented boundary

- Recognized Android compile/runtime configurations use checked public component
  identities and explicit observer artifact views, without changing caller
  attributes, variants, locks or checksum rules.
- Artifact enumeration is deferred out of resolution callbacks; each recorded
  occurrence retains its own start, graph snapshot and artifact result.
- A build-finished result is only a nonaccepting candidate. Preparation validates
  durable occurrence records and positive owned-process exit before accepting
  observer files. Late/incomplete activity must not become a successful receipt.

Separate source review and Python/Groovy parsing covered these exact tool bytes.
They do not establish actual Gradle behavior, process termination or SDK qualification.
Historical failed captures remain unchanged.

## Actual verification

The unchanged independent specification contains 18 cases. One synthetic
collector/byte-capture run executed **41 assertion slices: 38 PASS, 3 FAIL,
0 ERROR; zero whole-case passes**. No producer or actual SDK operation ran.

| Failed slice | Observation and remaining boundary |
|---|---|
| `002-c1-only` | Isolated finalization accepted an initially reduced, self-consistent occurrence list; original required runtime occurrence authority is unbound. |
| `003-omit-module` | Isolated finalization accepted an initially omitted module occurrence; selected membership and deduplicated modules do not prove every required artifact obligation. |
| `003-smaller-module` | Isolated finalization accepted a smaller substitute. Full preparation has independent checksum-membership checks, but this synthetic fixture does not bind that authority. |

All three expected outcomes remain **REJECT**. These are failed bounded slices,
not confirmed accepting defects in the complete production path. Source review
finds that fixed original references reject later replacement; initially incomplete
producer evidence is a different, still-unqualified boundary.

The [public freeze](../../freezes/sdk-observation-v1/README.md) preserves normative
case bytes exactly. The [harness](../../wiring/sdk-observation-v1/README.md) and
expectations are unchanged; only its documentation seal was removed for public
packaging. Static packaging checks passed, not a new semantic execution.

## Still required

Bind genuine original caller/occurrence and per-occurrence artifact obligations,
successful dependency relationships and exact project/local bytes. Exercise the
actual observer, process-exit/late-callback schedules, unchanged original checksum
authority and a safely reviewed fresh SDK operation. Then qualify resolution,
original serving, device admission and real RPC.

No accepted SDK binding receipt, installed owner-ready build or complete Feature
is established. Owner acceptance remains separate; central work stays held.
