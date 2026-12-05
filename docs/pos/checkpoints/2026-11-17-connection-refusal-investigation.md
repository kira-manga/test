# Post-partition connection refusal investigation

Production remains the reviewed `70c87400` code. The changes for this investigation
are test-only exception recording and a correction to the SDK experiment's timing.
No SDK fork, permission relaxation or product timeout/retry change was introduced.

## Observed results

- The genuine POS Master/two-Client metadata recovery case completed partition,
  automatic update to the other Client, fresh-current reconnect/catch-up, exact
  original lookup without mutation replay, Client process restart and existing-only
  Master process restart. All seven native closes completed. Reconnect succeeded
  on attempt1 in133ms; its recording contained no RPC failure.
- A healthy same-identity duplicate in the official SDK was refused while the
  original Client still completed a probe. Recorded static frames locate that
  `NotConnected/Negotiation/NotSent` at `RpcClientEngine.awaitReady:259`, which
  reports a closed/inactive attachment. This is a known mechanism, not proof of
  the historical POS failure's cause.
- The original SDK experiment's timestamps measured only11,051ms down; a diagnostic
  repeat measured11,059ms. A maximum3-second probe plus a fixed11-second delay did
  not establish the documented14-second input. Both old outcomes remain preserved.
  Corrected wiring waits the remainder of14 seconds independently of probe duration.
  The corrected run measured14,035ms down, reconnected in348ms and completed the
  final probe. The refusal was not reproduced under that condition.

The consumed SDK can produce this coarse error from more than one path. Its
generic exception boundary discards the original cause, while readiness can also
report a detached/closed link directly. A final error label alone is insufficient
to identify the old failure. Bounded private JVM exception recording now covers
actual reconnect, with exported summaries limited to exception types/static
frames. Raw recordings and messages are not published.

## Limits

The **historical POS-specific cause remains UNPROVEN**. No unchanged retry campaign
was used to claim it fixed. A future recurrence needs the recorded SDK throw point,
connection/socket observations and the original identity/lifecycle sequence before
attributing a defect or proposing an upstream change. Existing production recovery
already confirms transport close and retries with1s doubling backoff capped at30s;
current authentication and original-result checks remain mandatory.

These self-authored supporting checks are NOT independent or full frozen/platform/
owner acceptance. The SDK experiment uses synthetic memory identity/trust and no
POS authority; the POS case uses Linux SOFTWARE native/key support. Earlier competing-
interface Host-start prerequisites and initial sign-in unavailability are distinct
failure phases and must not be conflated with post-partition reconnect.
