# Exact SDK physical-session verification

[#268](https://github.com/ukkera/kmp-apps/issues/268) passed the named shared
qualification on production source `13103918` with official P2pKit `0.8.0-rc13`.
This increment adds test wiring, a frozen supporting mapping and this record.

The genuine Master and two Clients ran in three fresh Linux JVMs with isolated
LAN addresses. They used the actual POS provisioning, device admission, protected
Room store, official SDK, Client native journals and shared UI gateway. The
reviewed test reads the existing registered peer and identity scope under the
production ingress mutex. A bounded pause uses the existing diagnostic trace
once per scheduled call. Both observations occur in test code and use the real
SDK objects and current Master results.

| Check | Observed result |
| --- | --- |
| Original identity | Both Clients' exact registered physical and application sessions matched their native admission and issued employee identity. The separate same-device protected Master login also returned its original identity. |
| Caller cancellation | A real authentication callback paused after checking the original binding. The waiting Client caller cancelled before release. The original application scope and connection stayed current and succeeded on a subsequent protected read. |
| Delayed result and retirement | During a second paused callback, retirement revoked the original SDK application session. The old callback returned no private result. The actual old physical handle reached `Closed` and could no longer register. The Client's socket failure reported uncertainty, which preserved the distinction between a lost response and safe rejection. |
| Same-key replacement | Client 1 recovered the original SDK identity with the same observed SDK generation, independently connected and signed in again. Its new physical and application objects and protected connection differed. The old authentication owner and old issued access could not resume. Repeating retirement against the old handle left both the successor and Client 2's same original scope current and authorized. |
| Normal application flow | Both native-journal Client UI sessions observed the real Master update automatically. Master and both Clients confirmed resource closure. The executor confirmed all expected markers and zero process exits. |

A focused run on the same production source passed **123 RPC and 82 database
checks**, with zero failures, errors or skips. It used the existing physical-session,
authentication exchange and renewal, credential cleanup, current authorization,
and revocation tests. The prior full 243-method RPC suite and Android/desktop
compilation were verified on the same production source in the
[same-Host readmission checkpoint](2026-11-19-same-host-trust-readmission.md).

The first run had an SDK field-name error in the new test wiring. Two later runs
reached the expected old-link retirement but the harness initially misclassified
the post-close response. The underlying SDK reported `UnknownOutcome` and the POS
owner rejected delivery to the retired Client. The harness now recognizes the
exact retired-owner exception with a noncurrent directory and the observed owner
stack. The original expectation of zero private read data was preserved. The final
full run passed in 4m 58s. Failed inputs, source, logs and native roots were retained.

To reproduce from `apps/pos`, use the JVM-test `JavaExec` approach in the
[refresh checkpoint](2026-11-19-session-refresh-tcp-integration.md), with the same
`LanGenuineProcessExecutor`, `POS_DISPOSABLE_TCP_NAMESPACE=true` and
`ukkera.lan.singleNic=true`. Enable `ukkera.lan.exactPhysicalSessionSupporting=true`
and pass the absolute path to the
[frozen EPS v1.0.0 mapping](../../../qa/pos/lan-exact-physical-session-supporting-v1.json).
Use the exact mapped scenario without combining it with other opt-in extensions.

The EPS run is **self-authored, NOT independent** and uses Linux software key and
OS stand-ins. Native close-failure and pending retirement-waiter cases remain in
[#274](https://github.com/ukkera/kmp-apps/issues/274). The wider frozen authentication,
physical-session and business-ordering cases remain in the applicable
[#59](https://github.com/ukkera/kmp-apps/issues/59) work, with installed and owner
campaigns in [#63](https://github.com/ukkera/kmp-apps/issues/63) and
[#61](https://github.com/ukkera/kmp-apps/issues/61). The older intermittent
post-partition `NotConnected` cause stays unproven. Installer provenance retains
its earlier recorded source revisions.
