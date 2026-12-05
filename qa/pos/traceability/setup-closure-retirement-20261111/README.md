# Setup closure presentation retirement — 11 November 2026

Source `c09ca783` fixes retirement of the shared setup acknowledgement/checkpoint
screen. Previously deactivation only changed an unused flag, retained private
result/checkpoint/draft projections and did not cancel its in-flight work. Some
non-recorded gateway responses could update those projections after retirement.
User callbacks checked active-entry ownership without checking their exact
navigation token.

Deactivation now clears private projections/drafts immediately and cancels its
work. Only already selected original operation IDs remain for same-controller
recovery; the durable actor journal remains the source of truth. Every suspended
gateway return checks coroutine cancellation and the actual activation, entry,
attachment and navigation token before publication. A provider that returns after
cancellation cannot republish an old response or clear a successor's busy flag.
Runtime attachment/entry retirement permanently closes the old controller.
Same-entry reactivation explicitly refreshes protected reads. Draft edits use the
actual user-event token; stale callbacks cannot edit or dispatch. No durable
request/result, master authority, credential, business effect or native budget is
changed. Actual pending journals still prevent a replacement setup request while
an original is unresolved.

[Exact source/frozen-input binding](source-binding.json). Source inspection is by
the implementer, not an independent review. [Pre-execution STC wiring](../../wiring/setup-closure-retirement-stc-v1.md)
uses existing independent frozen STC-S04/S05 and RR2 expectations. The original
five draft methods retain every assertion; only actual navigation-token wiring
changed. Three additional controlled slices exercise retirement, delayed cancelled
responses/successor work and stale navigation. Their fixture has no actual master,
durable native storage, revocation or restart qualification.

[Focused execution](check-results.json): **14 methods passed, zero failures,
errors or skips** — eight setup-draft/lifecycle methods and six existing terminal
methods. Android UI compilation and both iOS UI klib compilations passed with POS
Gradle9.7.0 (`BUILD SUCCESSFUL in4m38s`). This is compilation on the available
host, not simulator/device execution. Refreshed source59eb79f7 Android and desktop packages include this change;
[package and startup evidence](PACKAGES.md) records their exact sources and limits.

Independent source review/semantic qualification, native runtime, complete
platform/Epic scope and owner acceptance remain open. Earlier native originals,
applications and unknown finalizations remain preserved. Central work remains held;
the auxiliary repository stays public under the latest owner instruction.

## Broader UI regression and collected Apple packages

At integration source `8f301ad4`, the [entire existing UI JVM suite](ui-full-regression-results.json)
passed **546 methods across70 suites**, zero failures/errors/skips. The test task
executed in one gated run; predecessor focused XML/reports were preserved first.
No frozen assertions changed. This broadens controlled UI regression evidence,
without native or complete workflow qualification.

[Apple packaging](ios-native-results.json), source `59eb79f7`, completed framework/
Xcode app linking, bounded exact-PID iPhone Simulator startup and the unsigned
Release device archive. All42 manifest and43 checksum entries verified after
artifact download. The retained screenshot shows the unconfigured entry chooser.
The device archive has no provisioning profile and cannot be installed on hardware
until authorized signing/provisioning. [Package links and installation steps](../../../../docs/pos/INSTALL-AND-TEST.md).

## Exact retained-package iPad startup — 11 November 2026

Run [42986166153](https://github.com/kira-manga/test/actions/runs/42986166153)
reused the exact source `59eb79f7` simulator ZIP from run42980098590, verified
its 25,634,429 bytes and SHA-256, and passed installation/launch on iPad Pro
13-inch (M5), iOS26.5, Xcode26.6. The original PID4785 remained visible after
five seconds. The retained screenshot shows the unconfigured English workspace
chooser. Zero Kotlin methods ran. [Artifact/input and evidence hashes](ipad-native-results.json).
This is Simulator startup evidence; native setup, custody, Master/Client and
physical-device/owner acceptance remain unverified. These packages precede the
subsequent review fixes.
