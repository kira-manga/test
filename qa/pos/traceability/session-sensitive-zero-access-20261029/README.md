# Shared sensitive-session cleanup and zero-access admission

29 October 2026 — bounded implementation/verification under [#50](https://github.com/ukkera/kmp-apps/issues/50).
Development remains incomplete; owner acceptance and central authorization are separate.

## Implemented boundary

- Retire private form descriptors, labels, readonly values, pending summaries and
  returned FOOD/result detail when a session attachment changes. Preserve entered
  input, explicit created/selected identities and minimal revision/unit/body refusal
  pins separately. A fresh protected form/row must supply replacement metadata.
- Preserve the original frozen request body/ID and earlier recorded knowledge.
  An unavailable protected detail reread neither undoes that result nor authorizes
  automatic submit, payment, refund or acknowledgement.
- Accept a durably authenticated, Master-confirmed initial session with no
  operational areas into the existing status/cleanup/logout surface. This grants
  no business or recovery authority and does not weaken Master checks.

Separate source review found no blocking finding after the explicit arrival-record
source/custody ID producers were corrected. The new UI checks retain the original
frozen observable expectations; the detail-retirement check does not prescribe an
unnecessary null internal representation.

## Actual verification

The first exact-source run executed **87 selected methods: 86 PASS, 1 FAIL,
0 ERROR, 0 SKIP**. The 63 UI methods passed (45 unchanged regressions and 18
bounded session/restoration slices). Of 24 client/journal methods, 23 passed.
Android localTesting and Desktop compilation tasks completed; the overall command
failed the legacy renewal assertion. [Exact sources and results](EVIDENCE.json).

The preserved LZA-C02 v1 fixture requires successful renewal with an unchanged
physical authentication-session ID. It received Unavailable rather than Current.
The older [public API contract](../../contracts/LOCAL-SESSION-RENEWAL-IDENTITY-v1.md)
rotates that issued identity while retaining the original work-session lineage.
The independently derived [version-2 specification](../../designs/local-session-zero-access-v2/FREEZE.json)
was frozen before execution. Its **ten client/journal assertion slices passed**, with
zero failures/errors/skips. They observe the fixed successor identity, both synthetic
credential markers and retained stored work cutoff through actual encrypted client
readers; they do not prove Master-side rotation or durable work-session lineage.
The [exact superseded v1 harness](superseded-v1-harness/README.md) is retained outside
active application test sources. The original failure is not a passing rejection test.

The initial **63 UI and 14 unaffected gateway/journal results**, plus Android/Desktop
compilation, remain applicable to the unchanged production/configuration inputs.
Only the four v1 gateway test files were replaced by four v2 files. Those unaffected
checks were not repeated; no initial failing-command result is relabelled as passing.

## Remaining requirements

Positive restoration of derived FOOD menu editors and selected recipients still
needs fresh exact source joins. Unavailable joins retain input inactive; stale
metadata is never reused and no replacement IDs are minted during restoration.
Receiving/opening source authority is not qualified by the two arrival ID markers.

Real Master/SQLite/admitted-RPC authentication, revocation/commit ordering, complete
original payment/effect fixtures, native reconnect/confirmed close, full sensitive
cleanup and installed-platform testing remain incomplete or unexecuted. The new
checks are controlled presentation/client slices, including real encrypted client
journal reopen, not complete financial, Master, RPC or process-restart cases.
The complete frozen pending-payment fixture still lacks a compatible production
command binding. Positive lost-refresh ordinary local re-login also remains unbound:
the current unresolved marker blocks ordinary sign-in, and the frozen fallback supplies
no explicit device-move consent. Neither gap permits automatic retries, fabricated
pending records or implicit consent. All whole-case completion and owner-ready claims
remain withheld.
