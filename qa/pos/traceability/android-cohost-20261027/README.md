# Original Android cohost checkpoint — 27 October 2026

Source `df95b401e06aebbff7e9e0e55295cc05199f2311de36c3b8342f60dc6553708a` (**782 inputs**), based on Git `8e66791a9747af00490001f00959b5c9024cdab9`.
Lead `/root` implemented, integrated, source-reviewed all17 affected production
files and executed unchanged regressions SOLO. **Not independent source review or
independent acceptance.** See SOURCE-AND-OWNERSHIP.json for per-file/evidence hashes.

- Android debug assembly and gateway/UI JVM/Android/desktop Kotlin compile: PASS402.062s.
- Existing UI regressions: **45 PASS**,42.514s; no failures/errors/skips.
- Existing security regressions: **139 executed,2 failures**,28.944s. Both are the
  existing ProtectedLocalStorageTest table-profile expectations; the phase is FAIL.
- Debug APK SHA256 `117a04bd7d166432fae17c9472e359a89d82b114569d4276c8e38ef7fd719ef4`; preserved locally at
  `apps/pos/.workspace/evidence/android-cohost-artifact/20261027T112323.614088Z/`. Not committed, installed or native-qualified.
- Native/Room/LAN/restart/restore/device and complete independent business acceptance:
  NOT_RUN. A compiled debug APK is **not** an owner-testing-ready POS.

The default app now uses the actual registered original master and protected
credential/intent journals. First enrollment, existing reopening and employee
sign-in are different actions. No default account, automatic token restoration,
key/file recreation, synthetic authority or permissive signature verifier.
See [runtime boundaries](../../../../docs/pos/ANDROID-LOCAL-CLIENT.md).

Independent `/root/qa_auth` designed the existing frozen auth-v1 cases. Listed
E001/E003/E006/E007 and I008/I012/I032/I033/I035/I038/I041 are related anchors,
not exhaustive new enrollment/native-head/foreground-lifecycle coverage or passes.
Focused independent design and physical/failure execution remain missing. No new
cases, inputs, assertions or expected values were authored/changed. No agents.

Latest database attempt remains the earlier09:58 packet: **test compilation FAIL**
at the removed raw throttle callback; zero DB tests executed. It was not rerun here.
Historical623/461 native-fixture XML is not current integration evidence. Do not
restore an unsafe production callback or bypass native/schema admission to green it.

REQUIREMENT-STATUS.csv retains105 features, **all141 scenarios**,79 gates.
All318 local/mixed complete requirements remain NOT_RUN. Only Q-BE-01..07 are
DEFERRED_NOT_PASS; mixed Q-BE-08..10 retain their local obligations. Structural
references and earlier results are navigation only, not inherited passes.

Interrupted two-journal enrollment and file/head mismatch still require explicit
recovery. Further employee/device enrollment, native publication trust, physical
money and the full four-activity local scope remain. **Incomplete; NOT owner-ready.**
Central implementation AND testing remain held until owner testing and approval.
Keep one heavy build and6GiB memory/8GiB disk reserves. Raw evidence stays local.
