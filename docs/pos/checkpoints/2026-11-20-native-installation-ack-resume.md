# Original native installation acknowledgement recovery

The [E3-004 shared implementation](https://github.com/ukkera/kmp-apps/issues/225)
recovers the original settled installation across close and reopen. The Master
admits the operational Room pool only after the native issuer acknowledgement
and a fresh complete history scan.

A pending original previously allocated the lifetime's single receipt-membership
index during its initial scan. The actual issuer acknowledgement succeeded, then
the post-acknowledgement scan encountered `BUSY` and entered `UNRESOLVED`. The
confirmed receipt was still observable. `RuntimeHistoryStartup` now constructs
the index from an already acknowledged native original. Each scan still validates
and closes the actual original reader before the native lifetime reobserves it.

The [supporting case](../../../qa/pos/native-installation-ack-resume-supporting-v1.json)
retains the same pending receipt through confirmed close and existing-only reopen.
Overlapping resume and read report busy while the signer is active. Cancelling
the initial waiter leaves the owned continuation running. A waiting observer sees
the same confirmed receipt. The Master enters `OPERATIONAL`, and repeated resume
and a second existing-only reopen recover the same receipt with one issuer
signature, one founding account, one installation history event and unchanged key
names across closes.

22 selected JVM tests passed with zero failures, errors or skips. The selection
covers the new recovery case, original device admission, owned Room startup,
receipt-membership data and setup result grammar. Android database code compiled
and the Android LocalTesting application compile was up to date. The failed
pre-fix run used the same supporting inputs and is retained.

The new case uses real Room and native owner flow on Linux with software-backed
keys. Installed Android execution, cuts with unknown native completion, and the
remaining independent original-ACK campaign stay tracked under
[#59](https://github.com/ukkera/kmp-apps/issues/59) and
[#61](https://github.com/ukkera/kmp-apps/issues/61).
