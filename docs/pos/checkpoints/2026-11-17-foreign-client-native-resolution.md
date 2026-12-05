# Foreign-Client native resolution and current-result delivery

Reviewed integration on `implement/ukkera-pos-local`, following `ffe6428d`.
This checkpoint covers #109, #355 and #356; it is not whole-product acceptance.

## Changes

- A different Client retains a fixed resolution in its own genuinely preallocated
  native catalogue. The original recording actor/device, Master UNKNOWN evidence,
  operation IDs and cash custodian stay unchanged. The separate retention purpose
  cannot create a Start, original observation or payment instruction. The Master
  independently checks the original, current resolver, actual native custody and
  complete fixed resolution before recording or accounting it.
- A denied LAN lookup can return the existing generic `UNAVAILABLE` application
  error after fresh current authorization. Original/result payloads keep their
  complete disclosure checks. The Client retains an unresolved outcome; this error
  never establishes absence or a safely rejected financial operation.
- Trusted clock sampling and same-owner continuity accounting are serialized.
  A controlled baseline reproduced a healthy concurrent sample being mistaken
  for rollback. Real regression, changed issuer/boot and missing continuity still
  permanently deny. Returned observations survive caller cancellation; revocation
  remains independent on the original atomic state. No time limit was increased.

## Verification

The final run passed **1,448 database/RPC tests**, with **15 existing opt-in skips**
and zero failures/errors. Android LocalTesting and desktop compilation passed.
The seven new clock DATA controls also passed with 31 existing focused security
checks; these overlap the final full database suite and are not extra test counts.
The preceding store regression passed sales629, inventory183 and catalogue401;
its native/financial sources are unchanged, but it preceded the clock fix.

The genuine Master/two-Client TCP scenario completed:

1. Both Clients authenticate and obtain protected reads/snapshots.
2. The resolver Client forces and reads back its native record, then is actually
   killed before the next ACK. Independent inspection finds UNKNOWN, no SQL
   resolution and no payout; Master and the other Client close certainly.
3. Existing-only processes reopen the same native identities/catalogue and resume
   the same resolution ID. Accounting and exact retries produce one payout:
   cash77,200, payout22,800. Wrong digests disclose no original, and exact recovery
   succeeds afterward; foreign private access and logged-out UI remain denied.
4. All three resumed processes close certainly. A further existing-only Master
   opens OPERATIONAL, authenticates currently and confirms unchanged originals,
   one result/journal/audit/outbox per selected operation, and one payout.

## Limits and remaining work

These are **self-authored, NOT independent** supporting checks with real Linux
files, cryptography, force/readback and TCP, using SOFTWARE platform stand-ins.
The process case proves the supplier route; it does not qualify every retail/FOOD
route, installed Android/Windows/macOS, iOS composition, the full frozen LAN
campaign, or owner acceptance. The five finite native profiles have component
coverage; the installed distributed compositions checked here are JCA.

Earlier failed inputs, native originals and results remain preserved. The clock
race is reproduced, but the exact latch cause in the earlier native fail-stop
was not logged. Initial sign-in unavailability and the intermittent post-partition
`NotConnected` cause remain unproven; this pass does not retrospectively diagnose them.

#110 FOOD/cold verification and final combined checks remain. #107 still requires
the authentic retired V1/V2 physical reservation-source qualification described
in the [legacy checkpoint](2026-11-17-legacy-original-ancestors.md); no source or
authority substitute was introduced. Existing installers remain the older
`3d7b4ca4` packages and must not be labeled with this newer source revision.
