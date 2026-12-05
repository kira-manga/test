# Authority changes and the command commit

[#275](https://github.com/ukkera/kmp-apps/issues/275) verifies the shared protected
writer and original-result boundary using eight ordered Room schedules and a
separate native cash-command scenario.

| Authority change | Command commits first | Authority change commits first |
| --- | --- | --- |
| Employee disable | One complete original and effect set preserved | No command or result effects |
| Session revoke | One complete original and effect set preserved | No command or result effects |
| Device admission withdrawal | One complete original and effect set preserved | No command or result effects |
| Policy reduction with an explicit recovery denial | One complete original and effect set preserved | No command or result effects |

In every schedule, the competing operation was held across a real Room writer
boundary. Once the current authority denied access, stale lookup and retry
released no result and created no records. These schedules use the production
protected mutations with controlled principal, clock and software key inputs.

The native case queued logout while an accepted cash command was holding the
protected writer. After cancellation of the caller, the original operation
committed and logout revoked the old session. The old credential could neither
read the result nor write another pay-in. An independent current session and an
existing-only Master reopen recovered the exact original. The database retained
one pay-in and 111,400 minor EGP units. The later refused command had no effects.

**46 methods passed** across the native and controlled runs, including the four
methods that scoped both writer orders to each authority change. Existing genuine
TCP employee-disable and trust-withdrawal cases cover the actual enrollment,
revocation, scoped response retirement and current reconnect boundaries.
The Linux software-custody evidence has explicit schedules. Cross-platform owner
execution and broader overlapping physical/result delivery remain separate.

- [Paired employee disable](2026-11-19-paired-employee-disable.md)
- [Exact SDK session and result retirement](2026-11-19-exact-sdk-physical-session.md)
- [Device withdrawal and native restart](2026-11-19-device-trust-cold-history.md)
- [Current authority for exact original results](2026-11-19-current-authority-result-recovery.md)
