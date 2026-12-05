# Selective cleanup after policy change

[#273](https://github.com/ukkera/kmp-apps/issues/273) ends a denied or retired
workflow subscription after delivering its terminal result. The controller
discards its denied selection and any deferred page so initial-read cleanup
cannot mount that selection again. Existing original-operation custody and
independent negative cleanup still run.

In the native supporting case, an employee mounted a private cash view and
staged a pay-in in the encrypted Client journal. The Master removed
`CASH_READ` through actual head-authorized activation. The retired adapter
reported `SESSION_ENDED` and completed its stream. The same employee stayed
signed in with a successor adapter. The protected cash-session read was
denied and the successor showed no private cash records. Inventory and
lookup of the exact staged original remained available. That original had
zero result, journal, audit and outbox rows.

The source passed 49 UI, 37 gateway and 3 native checks. Android gateway
and UI compilation completed. The Android LocalTesting and desktop compile
tasks reused their valid outputs. In a separate unchanged three-process LAN
case, both Clients authenticated and automatically received a real drawer
update. All three owners confirmed close.

The supporting case uses Linux POSIX files and software custody, with a
deterministic cut after the initial page. Earlier preparations that refused
before the policy commit and the first unconfirmed Master close are retained.
Their causes remain unproven. The supporting mapping records the exact
retired-attachment outcome, distinct from the current protected query
denial. Physical-device execution remains in the owner campaign.
