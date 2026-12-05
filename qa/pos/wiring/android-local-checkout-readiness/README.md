# Frozen Android checkout driver

Executor: `/root/android_checkout_executor`. Designer: `/root/android_checkout_test_design`.
The unchanged packet is `../../freezes/android-local-checkout-readiness-v1`.
This directory contains executable wiring, not another design or an execution result.

`driver.py verify` checks all frozen member bytes and wiring syntax without a build or device.
`driver.py prepare --binding FILE --out NEW_DIRECTORY --fixture M-CART --intent checkout` writes a sealed,
credential-free input packet from the frozen fixtures. Use a separate fresh run for `PAIR`.
The binding must record the lead's APK/source/profile facts before runtime execution.
Credentials are supplied in a separate private JSON file, never in a binding or result.

## Prioritized native setup/login diagnostic

`preexecution-diagnostic-v1.template.json` records the lead's separately selected
`qa.ba.setup` fixture and its 19 exact requested grants. It is deliberately not frozen P1.
The remaining artifact/device/network fields and runtime slot must be bound by the lead;
a draft is rejected at runtime. Prepare with `--intent native-setup-diagnostic` and use
the matching instrumentation `task` argument:

```sh
python3 qa/pos/wiring/android-local-checkout-readiness/driver.py prepare \
  --binding BOUND_DIAGNOSTIC_FILE --out NEW_DIRECTORY --intent native-setup-diagnostic
adb -s emulator-5582 shell am instrument -w \
  -e task native-setup-diagnostic -e input_path /data/local/tmp/SEALED_INPUT.json \
  -e input_sha256 SEALED_INPUT_SHA256 -e credential_path /data/local/tmp/PRIVATE_CREDENTIALS.json \
  com.ukkera.pos.independentqa.alcr/com.ukkera.pos.independentqa.alcr.AlcrInstrumentation
```

Runtime staging and invocation are lead-owned and require the heavy slot. Never print the
credential file. The driver binds the actual service's public same-process `SetupBinder.controllers`
getter, invokes its retained `LocalSetupController` methods once, matches the complete native
company/branch/account review to the explicit requests, submits real installer/head/employee
passwords, enrolls the original client once, and signs in separately through the real gateway.
No controller/owner is constructed or injected. An existing/pending original stops the NEW
diagnostic; no reset, replay or replacement is performed. Every phase/problem transition is
returned as a credential-free event. Output is **L2/L3 integration, NOT L4 UI acceptance**, with
zero attempted ALCR cases and zero passes, even if setup/login succeeds.

The host preparation default is `inspect`, not a financial mutation. Instrumentation requires
its explicit task to match the sealed input intent. Inputs declare planned case slices only;
assessment uses actual attempted case IDs, never planned IDs from an inspect/early-blocked run.

The lead can attach the separate instrumentation module without changing the POS registry:

```sh
./gradlew --offline -I ../../qa/pos/wiring/android-local-checkout-readiness/attach.gradle :qa:android-local-checkout-driver:assembleRelease
```

Run that command from `apps/pos`, under the lead's single heavy slot. The lead signs the
driver and production APK with the same existing local key. The driver manifest targets
`com.ukkera.pos.local.testing`; it does not change the production application or its guard.

After the lead starts instrumentation, `driver.py ui --binding FILE --credentials PRIVATE_FILE
--out NEW_DIRECTORY --journey native-P1` drives real native setup through visible controls.
`native-P0` leaves the optional grants empty. `signin` performs the separate employee UI login.
UIAutomator evidence redacts every editable/password value; `FLAG_SECURE` remains enabled.
There is no data-clear/reset, seed, fake head approval, additional master, or central call.

The instrumentation runner waits for that genuine production cohost to be connected. It uses
the application's public branch gateway, real local authentication, durable workflow staging,
native original-payment recording, and protected read projections. Private credentials and
the prepared input packet are read through the instrumentation shell FD; do not print their
contents. Runtime invocation and output collection are lead-owned; see `driver.py --help`.

`driver.py assess --input OBSERVATIONS.json --out NEW_DIRECTORY` compares only independently
observable numeric fields to the unchanged frozen oracle. Missing fields stay BLOCKED;
successful slices stay PARTIAL. No complete ALCR case, original scenario, device/hardware
qualification, registration, or full local readiness can pass from this limited driver.

Current prerequisites: genuine TQ and ALCR-001/002 are blocked. Strict P1 has no setup,
catalog-activation, warehouse/drawer/tender administration or general stock-correction grants;
if those fixtures cannot be established by a distinct authorized production setup actor,
the strict checkout slice stops before a workaround. An explicitly selected exploratory
fixture can help diagnose those production paths but is always EXPLORATORY_NOT_ACCEPTANCE.
Unbound auth/transport boundaries, LAN clients, physical hardware, fiscal qualification,
fault schedules and complete effect tuple E remain unexecuted obligations of the frozen cases.
