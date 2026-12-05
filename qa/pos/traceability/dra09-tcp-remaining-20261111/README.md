# DR-A09 remaining TCP executor wiring — 11 November 2026

Status: **PASS within the supporting scope below**. Clean source
`feca8d21cbcbcf66e8978015b7ec1ad774656463` passed all **8 TCP methods**
(**11 fresh Host/Client endpoint pairs**) and the **8 unchanged in-memory methods**,
with zero failures/errors/skips. This successor wires the existing independently
frozen DR-A09-03–08 to genuine official JVM TCP endpoints; it changes no production
source or independent oracle. [Source-bound results and XML hashes](results.json).

The [frozen expectations and original eight in-memory methods](../dra09-official-rpc-bridge-20261109/README.md)
and [earlier direct/bridge TCP passes](../dra09-two-endpoint-tcp-20261109/README.md)
remain intact. This increment changes test execution only. No production source,
SDK version, approving provider, persisted format or frozen expectation changes.

| Frozen ID | TCP executor observation |
| --- | --- |
| DR-A09-03 | Exact validated recorded data without a consumer; no marker or Receipt; Host body retained for the frozen 1.5-second interval after return. |
| DR-A09-04 | Consumer failure propagates; body retained without a Receipt; same original recovered by lookup, with one execute and one lookup. Lookup acceptance forces its marker before returning. |
| DR-A09-05 | Caller cancellation while consumer waits propagates as cancellation; one execute, no marker or Receipt, retained body. |
| DR-A09-06 | Separate fresh endpoint pairs for deny before call, official selected-Host trust revocation before call, and denial during acceptance. First two have zero Host admission; the last suppresses success and Receipt while retaining the completed result. |
| DR-A09-07 | Separate fresh pairs for mismatched actor and operation in genuine typed Host responses; reject before consumer, preserve retained body, no marker or Receipt. |
| DR-A09-08 | v2-only Host refuses the fixed v1 bridge call before handler entry: UnknownProcedure, one refused attempt, zero admitted/completed calls, no consumer or marker. |

`Dra09TcpNamespaceSupportingTest` retains the existing DR-A09-01/02 assertions
and adds six methods, including three currentness and two typed-response
variants. `Dra09TcpRefusalEndpoint` runs each new variant in its own Host/Client
JVM pair with distinct network namespaces joined by an isolated veth pair.
Both use official `RpcPlatform.jvm`, strict `OrganizationLan` and pinned
P2pKit `0.8.0-rc12`. No reflection, transport SPI replacement, proxy or hairpin
exception is used. Files coordinate observations and force the synthetic durable
marker; RPC requests, results and Receipts use actual TCP sockets.

The original eight in-memory test methods, original DR-A09-01 endpoint body,
and original DR-A09-02 endpoint remain unchanged. Source/input hashes are in
`preexecution-binding.json`; the focused command selects all eight TCP methods,
the original eight memory methods and the preserved acceptance/FOOD regressions.

```sh
POS_DISPOSABLE_TCP_NAMESPACE=true ./gradlew :core:database:jvmTest \
  --tests 'com.ukkera.pos.database.independent.dra09officialrpc.*' \
  :adapters:app-gateway:jvmTest \
  --tests 'com.ukkera.pos.app.gateway.independent.durableresultacceptancev1.*' \
  --tests 'com.ukkera.pos.app.gateway.independent.foodfinancialrpcv1.FoodFinancialRpcGatewaySupportingTest' \
  --tests 'com.ukkera.pos.app.gateway.independent.foodfinancialrpcv1.FoodFinancialRpcEncryptedJournalSupportingTest'
```

The opt-in requires a disposable Linux executor with namespace/veth capability
and JDK 21. Without opt-in, TCP methods skip and do not qualify TCP behavior.
Controlled memory identity/trust stores, pre-established out-of-band public
fingerprint pins and synthetic POS approval/association DATA remain test inputs.
No native key custody, pairing/enrollment ceremony, admitted POS employee/device,
Room/financial durability, packet capture, network fault/partition campaign,
crash/power-loss recovery, installed platform or owner acceptance is established.
Host payload retention/drop is the Receipt observation; it does not prove
exactly-once execution, record eviction or arbitrary Receipt retry delivery.
Epic #3 and Issues #16/#48/#59 remain open.

## Preserved first execution failure

Source `f6e34d80` stopped at test compilation: the namespace launcher’s local
`command` helper shadowed the ProcessBuilder getter/setter. No TCP method ran.
The successor uses an explicit ProcessBuilder receiver; original assertions and
frozen expectations are unchanged. The failed command log is retained locally.
The corrected source still requires execution; `compile-correction-binding.json`
records this correction without overwriting the first source binding.

## Executed successor

The corrected clean source passed `BUILD SUCCESSFUL in 2m 24s`, with 56 tasks
(17 executed, 39 up-to-date). All 16 selected database methods executed freshly,
including the original two TCP methods and all six new methods. The 11 endpoint
pairs cover the three currentness variants and two typed-response variants with
separate Host/Client processes. Each new negative acceptance path observed the
frozen 1.5-second retention interval after caller return. Failed acceptance's
same-original lookup completed with one execute, one lookup and a forced marker
before the recovery Receipt. No POS production defect appeared in this selection.

The preserved gateway selection passed **21 methods, zero failures/errors/skips**
in the preceding `f6e34d80` attempt, before database test compilation failed. Its
production and test inputs were unchanged by the launcher correction, and Gradle
reported that task **UP-TO-DATE** in the corrected run. The combined selected
reports contain **37 methods / 5 suites, zero failures/errors/skips**, spanning
these two attempts. This is not a claim that all 37 reran at the corrected head.
The original failed command log, both executions' reports and synthetic endpoint
diagnostics are retained locally; generated reports/binaries are not published.

The original eight memory methods and both earlier TCP endpoint bodies remain
unchanged, verified against their pre-wiring bindings. These are supporting
observations of the existing frozen cases across two execution layers, not
37 independent scenarios or complete admitted/native POS qualification. No new
Android/iOS/desktop package or native/platform acceptance is claimed.
