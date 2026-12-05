# Stored administration and client retirement — 11 November 2026

Supporting wiring of unchanged STC-S10 and QA-AUTH-I013/I014 expectations to the
actual grouped Room service and two public client roots. The existing auth-v1
fixture supplies A, independent B and scoped administrator M. A and M sign in
through genuine authentication and separate encrypted journals. M reads the
current target, prepares an exact original, and submits disable or reset through
the public administration gateway; A's next administration observation must deny
and retire its local root. Ordinary scoped denial is a separate control.

[Initial source/observable binding](preexecution-binding.json) ·
[Corrected endpoint-identity candidate](preexecution-binding-candidate.json) ·
[Exact-original receipt observation](preexecution-binding-original-lookup.json) ·
[Decoded-original observation](preexecution-binding-decoded-originals.json) ·
[Full-regression diagnostics successor](preexecution-binding-full.json).

The initial execution compiled but all three methods failed during fixture setup:
`LocalMasterClientConnection` requires the administration interface to be the
exact authentication endpoint object. The counting wrapper initially exposed
only authentication and supplied the unwrapped administration endpoint. This
was correctly refused before the assigned assertions. The candidate delegates
both interfaces to the real grouped endpoint and supplies that exact wrapper
for both connection interfaces. All assertions and grants are unchanged.
Failed reports and private observations are retained locally.

The first corrected candidate passed the scoped-denial control and reached
`APPLIED` in both mutation methods, then failed the harness assumption that
submission returns a full receipt immediately. The public pending-result contract
permits a null receipt; submission retains the observed event ID. The successor
uses an explicit lookup of the **same original request** before checking receipt
and pending-result equality. It does not repeat submission or allocate another
identity. This corrects observation wiring, not the frozen disable/reset or
retirement expectations. The two failures remain retained.

The exact-original lookup then succeeded in both mutation methods, as did local
terminal retirement. Both methods stopped at the next incorrect harness
assumption: byte-identical encrypted credential files. A retained authentication-state write
can change the credential journal revision, phase or encryption bytes without
erasing originals. The later redacted observation identifies `REFRESH_PENDING`,
not a completed revocation. The unchanged empty financial-intent file hashes matched.

The next observer invokes the actual internal encrypted reader and validator
through read-only test reflection. It compares the original session's local ID,
identity, login, binding, session ID/generation, deadlines and access/refresh
material digests, plus the other original-record counts; decoded secrets are
destroyed in `finally`. It does not reconstruct plaintext, modify a field, call
an authority constructor or add a production API. Empty financial-intent file
hashes still compare byte-for-byte. This corrects how the frozen preservation
observable is read; credential ciphertext immutability was not a frozen promise.
This reflection is test instrumentation, not a qualified public client API.

The decoded-original focused execution passed **three methods, zero
failures/errors/skips**, in **1m 44s**. No relevant source changed during execution.
The final successor adds only redacted credential revision, retained-session count
and retained authentication phase/revoked diagnostics to the private observation journal;
inputs and assertions are unchanged. The full database regression of that exact
successor passed in **4m 2s**: **1,079 methods / 100 suites, 1,077 passed, zero
failures/errors, two existing TCP namespace skips**. All three new methods passed
again. The two skips are the existing `Dra09TcpNamespaceSupportingTest` methods;
no new TCP result is inferred. Bound sources stayed unchanged in every execution.
[Results and report/observation hashes](results.json).

The redacted final observations distinguish retained facts from encryption bytes:
in each mutation method A's journal advanced from revision 2 / `RETAINED` to
revision 3 / `REFRESH_PENDING`, retaining one session with `original_revoked=false`.
The gateway's refresh attempt is durably unresolved; this is **not** successful
renewal, confirmed client revocation or completed cleanup. The scoped-denial
control remained revision 2 / `RETAINED`. The original identity, binding, session,
deadlines and token digests matched; empty financial-intent bytes were unchanged.
No original identity was replaced or cleared to make the checks pass.

The full regression command is `./gradlew :core:database:jvmTest --console=plain`.
Earlier database/TCP executions keep their individual source boundaries.

Tested source is base `7be48136f05a9e85a16042868697ecd77d0eb57f` plus the exact new
test and two existing-fixture accessors declared in the bindings. All original
fixture bodies, grants and flow/helper assertions are unchanged. These are
implementer executions of existing expectations; no independent execution or
review is claimed. The test uses a Linux/POSIX JVM host.

From `apps/pos`, using the project JDK 21 toolchain:

```sh
./gradlew :core:database:jvmTest \
  --tests 'com.ukkera.pos.database.RoomAdministrationClientRetirementFrozenSlicesTest' \
  --console=plain
```

No production or frozen input changes.
This is implementer execution wiring, not new independent design or review.
Full cases, populated financial/private state, native custody/history/approval,
RPC, process restart/crash, platform and owner acceptance remain unqualified.
