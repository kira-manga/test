# Durable cash intent and atomic outcome

[#270](https://github.com/ukkera/kmp-apps/issues/270) qualifies one counted non-sale cash
pay-in through the real same-device Client workflow gateway, encrypted intent journal
and protected Master writer. The case follows the frozen supporting mapping in
`qa/pos/durable-cash-intent-native-supporting-v1.json`.

The Client staged the exact operation and closed. Its existing journal reopened with
the same staged ID and display, and the Master confirmed the original was absent.
The caller then submitted once and was cancelled after the actual writer accepted the
operation. The accepted work committed while the caller received no result. No new
operation or resubmission was used to recover it.

After confirmed Client and Master close, existing-only reopen and fresh sign-in recovered
the exact retained result and unacknowledged state. Lookup and retry returned the same
outcome without repeating the pay-in. Changed amount under the same ID conflicted, and a
fresh stale-revision request produced a durable refusal. Acknowledgement cleared the
Client pending entry while preserving the Master record.

Read-only inspection found one cash movement from 100,000 to 111,400 minor EGP units,
with cash revision 1. The applied original and the stale refusal each had one result,
journal envelope, audit event and outbox row. A missing local ID stayed unresolved.

The native supporting case and 33 focused controls passed across two runs. The controls
cover pre-commit rollback, post-commit uncertainty, concurrent retry, native journal
reopen and an unknown journal write with a withheld receipt. The first run exposed a
test equality error on the typed absence reply. The corrected test checks its type
and exact ID with the same frozen expectations.

The native case uses Linux POSIX files and software key custody. Its interruption
cancels an accepted application waiter. TCP interruption, installed-device behavior
and the owner's checkout campaign have their own verification.
