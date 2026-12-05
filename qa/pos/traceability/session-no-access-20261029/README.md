# Shared no-operational-access sessions — 29 October 2026

**Implemented and separately source-reviewed; bounded automated checks passed.**
[#50](https://github.com/ukkera/kmp-apps/issues/50),
[#58](https://github.com/ukkera/kmp-apps/issues/58) and
[#59](https://github.com/ukkera/kmp-apps/issues/59) remain open.
[Exact source, selected methods and results](EVIDENCE.json).

## Integrated behavior

- An already valid employee session can adopt a protected current policy with no
  operational areas without inventing logout. The shared status screen exposes
  only session controls; it grants no business or result-recovery access.
- Withdrawn private entry state, confirmations and quarantined route history are
  cleared. Later regrant creates fresh entries rather than reviving retired input.
- Restored routes are bound to the exact attachment before and after suspended
  checks. A newer still-valid session cannot authorize completion of an old route
  check, and a route list cannot mix attachment generations.
- English/Arabic status and existing renewal/sign-out controls live in `commonMain`.
  The session-only route is non-restorable and omitted from route checkpoints.
  Native connection ownership, master authorization and existing persisted/RPC
  formats are unchanged. Fresh zero-grant sign-in remains outside this increment.

## Actual verification

The corrected source-stable checkpoint executed all five requested Gradle tasks.
All **74 selected methods passed**, with **zero failures, errors or skips**:

| Check | Actual result and boundary |
|---|---|
| Shared gateway / encrypted JVM journals | 14 assertion slices passed: current/retired adapters, zero-area policy, permission-refusal classification, retained revocation intent and pending route checks. Journals reopened through production APIs; session replies remain controlled, not admitted RPC. |
| Shared runtime / navigation / recovery presentation | 11 assertion slices passed, including original unresolved-ID controls, private entered-search retirement, stale callbacks and quarantined route history. These do not supply complete financial bodies or protected reports. |
| Rendered shared application | One actual Compose status-screen slice passed with entered private search, subsequent semantic disappearance, session-control visibility and unchanged controlled dispatch counters. This is not pixel/late-frame, native-input, Arabic-layout or installed-device acceptance. |
| Existing UI JVM regressions | 45 unchanged tests passed. |
| Protected authentication-storage contracts | Three LAS-002 profile/typed-coordinate, AAD-distinction and empty/oversized-length slices passed in `core/security`. No protected database or native-key acceptance is inferred. |
| Android localTesting / Desktop compilation | Both compilation tasks executed successfully. No APK/device or Apple runtime result is established. |

The first attempt stopped at a new rendered-test API mismatch, before UI tests
executed. The receiver wiring and a separately identified wrong-owner controller
observation were corrected and re-reviewed. Frozen inputs and observable expected
results were unchanged; the original failure remains recorded in the evidence.

## Frozen requirements and unverified scope

The original [33 session cases / 70 variants](../../freezes/local-session-presentation-v1/README.md)
and the new [six no-access](../../designs/local-session-no-access-v1/README.md),
[three route-restoration](../../designs/local-route-restoration-v1/README.md) and
[12 protected-storage](../../designs/protected-auth-storage-contract-v1/README.md)
cases remain **NOT_RUN as complete cases**. Partial methods are not whole-case passes.

Still required: genuine master/persistence/admitted-RPC and revocation ordering;
full original financial tuple/effect recovery; populated sensitive report, cart,
form, cache and subscription cleanup; native reconnect/confirmed close and restart.
The COSTS late-error slice is not a valuation-report workflow. Zero-grant
admission/renewal and narrow post-removal monetary recovery mappings remain open.

The seven removed-API calls across six historical database tests are unchanged;
their compilation incompatibility and two preserved protected-storage failures
are not repaired by the three new security contract slices.

Owner/device acceptance remains separate in #61. No whole Feature completion,
current owner-ready build, production readiness or central authorization is claimed.
