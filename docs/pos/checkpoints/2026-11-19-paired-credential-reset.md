# Credential reset for employees signed in on paired Clients

[#361](https://github.com/ukkera/kmp-apps/issues/361) follows the
[same-device reset qualification](2026-11-19-delegated-credential-reset.md)
and the [paired employee-disable fix](2026-11-19-paired-employee-disable.md).

A Master operator could reset the credential and revoke the target's sessions
while the target used a paired Client. The original capture omitted the typed
reset proof when the target session's device differed from the operator's.
A fresh Master held the retained history with
`NON_INSTALLATION_CAPTURED_AUTHORIZATION_FACTS_UNJOINED`. The baseline run
completed the live reset, fresh replacement login and exact result lookup.
The cold diagnostic identified the sole account administration event as
`UNKNOWN_EVIDENCE`. Both records are preserved.

The reset now captures the exact before-account and checks every retained
interactive session against its original access and refresh issuance during
native replay. These issuances were independently joined at their actual
admission and issuance cuts. The existing operator authorization, protected
final decision, native replacement credential, revision and exact account and
audit images are still required. The wire and storage formats are unchanged.

The [supporting fixture](../../../qa/pos/lan-paired-credential-reset-supporting-v1.json)
runs against the real isolated native Master and two TCP Clients. It verifies
one authorized counted cash opening, revocation of the original target session,
refusal of the old password on a fresh transport, and a current replacement
login for the same employee and paired device. That login recovers the exact
opening result. The independent Client remains current. After all three
confirmed closes a fresh existing-only Master reads one exact reset receipt,
one original opening and zero later business effects.

The unchanged paired disable and cold-replay fixture also passed. All 17 focused
cohost reset, authentication and authority checks passed with zero failures,
errors or skips. Database JVM and Android compilation passed. The Android
LocalTesting and Desktop application compile tasks completed with their
application outputs up to date.

For the paired reset case, run `LanGenuineProcessExecutor` on the database JVM
test runtime classpath with the linked frozen mapping, `POS_DISPOSABLE_TCP_NAMESPACE=true`,
`-Dukkera.lan.singleNic=true` and `-Dukkera.lan.pairedCredentialResetSupporting=true`.
The tests use Linux software custody. Full runtime and installed-device scope
remain in [#59](https://github.com/ukkera/kmp-apps/issues/59) and
[#63](https://github.com/ukkera/kmp-apps/issues/63).
