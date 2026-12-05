# Delegated employee enrollment and recovery

The shared [E3-038 deliverable](https://github.com/ukkera/kmp-apps/issues/258)
covers scoped employee discovery, delegated creation and exact original recovery.
Live creation from a paired Client already reached the protected Master writer.
Cold replay used the cohost admission to check that creator, so the Master
refused the same history on restart.

The creation comparison now uses the exact earlier native admission already
joined in the same traversal for that paired device. It verifies the admission
against the chronological census and rechecks the creator's issued access at
the four recorded moments, the account and credential revisions, the active
policy, the named target, the delegation ceilings and the configured
authentication profile. The original native-final and complete image and
lineage comparisons still apply.

## Verified on the reviewed source

- The previously failing Master reopened its original history operationally.
  The creator retrieved the exact result. The new employee used the original
  credential and the delegated own-cash permission.
- In the fresh normal scenario the exact named creator discovered the current
  policy and admitted devices. An outside target and an undelegated grant were
  denied. The actual encrypted Client journal retained the original, the Master
  created one account, and the normal retry returned the same receipt.
- In the separate reply-loss scenario a real TCP relay held the response.
  The Master's protected directory confirmed the new account before the relay
  dropped the reply. The old UI reported the original as unresolved and could
  no longer read it after retirement. The still-open encrypted Client journal
  held the same dispatched original. Existing-only Client reopen and fresh
  authorization recovered the applied receipt. Retry returned that original.
- Both scenarios denied a second current actor access to the creator's original.
  Both Clients observed the real Master update automatically. Master and both
  Clients confirmed closure, and a fresh Master JVM reopened the same data.

The final gated build passed the three process checks and **28 focused tests**
with zero failures, errors or skips. The focused tests include existing
employee-creation RPC, policy, native employee sign-in and device-history checks.
The prior attempts and their sources were preserved. One fixture omitted the
native custody needed by its reopened Client. Another normal run reported a
business-journal attachment refusal whose exact cause remains unproven. In the
first reply-loss run a fixture barrier waited for the ordinary reply marker
after the original had already been recovered. The final fixture supplies the
real Client binding from first setup and synchronizes the denial check on the
appropriate completed operation in each scenario.

Use the JVM-test `JavaExec` in the
[session refresh checkpoint](2026-11-19-session-refresh-tcp-integration.md).
Keep `LanGenuineProcessExecutor`, `POS_DISPOSABLE_TCP_NAMESPACE=true` and
`ukkera.lan.singleNic=true`. For normal enrollment use
`ukkera.lan.delegatedEnrollmentSupporting=true` with the absolute path to the
[normal mapping](../../../qa/pos/lan-delegated-enrollment-supporting-v1.json).
For reply loss also set `ukkera.lan.delegatedEnrollmentLoss=true` and use the
[reply-loss mapping](../../../qa/pos/lan-delegated-enrollment-loss-v1.json).

The two new LAN scenarios are self-authored supporting tests using actual
POS services, protected storage and the official SDK with Linux software keys.
Installed checks remain in [#63](https://github.com/ukkera/kmp-apps/issues/63)
and owner acceptance in [#61](https://github.com/ukkera/kmp-apps/issues/61).
Exceptional native close qualification remains in
[#274](https://github.com/ukkera/kmp-apps/issues/274).
