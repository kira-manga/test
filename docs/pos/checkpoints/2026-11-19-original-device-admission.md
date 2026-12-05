# Original device admission after withdrawal — 19 November 2026

Issue [#265](https://github.com/ukkera/kmp-apps/issues/265), child of
[native admission #49](https://github.com/ukkera/kmp-apps/issues/49).
The owning issue records the integrated commit on `implement/ukkera-pos-local`.
This is primary review and self-authored supporting qualification, **not independent
or installed-device acceptance**.

## Defect and fix

A new initial Client could not be prepared after another Client was withdrawn.
Initial admission reconstructed its census from C1 and consumed INSERTs, then used
the installation-only revision-zero codec. That cannot represent the current
withdrawn row. After correcting preparation, consumption still compared the current
BEFORE digest with the earlier active INSERT digest.

For an initial definition containing revised or withdrawn retained admissions, the
existing actual native history reader, complete scanner, closed source and current
cut checks now qualify the complete protected census. The original Master remains
its exact admitted revision-zero C1; the new target is absent and revision zero.
Scope, identity, key, fingerprint, capabilities, status, revision, count and canonical
order must match the approved definition. The keeper may advance only by this exact
original's forced dispatch. Actual frame entry retains immutable BEFORE digests for
that one writer; effect retention must match them. This stores no reusable authority.

The ordinary all-zero initial lane and existing readmission checks remain strict.
Actual target possession, fresh named-head authority, expiry, protected recapture,
final native checks, durable effects and confirmed driver settlement remain required.
No persisted/wire format, schema, signing identity, employee permission or SDK/native
deadline changed. Refusal diagnostics add only the fixed public native reason enum.

## Verification

Three genuine initial-admission supporting methods passed on the final source:

- IAD01: actual initial admission, discarded settled service reply, exact lookup and
  three retries; only admission/throttle/event inserts; unrelated protected/business
  rows unchanged; confirmed native close and OPERATIONAL existing-only reopen.
- IAD02: a foreign actual Master refuses the original without changing its own state.
  Reopening the original Master preserves approval DATA while the obsolete unused
  privileged approval remains unavailable and creates no effects.
- IAD03: a new initial device after another device's withdrawal, three original
  retries, unchanged withdrawn admission, OPERATIONAL cold reopen and both exact
  original receipts. The original positive/cold assertions remained unchanged.

The separate final compatibility run passed **93 methods**: 67 security DATA/codec
checks, three existing genuine native readmission/replacement/stale-approval methods
and 23 frozen retained-admission workflow methods. The three new initial methods and
93 compatibility methods had **zero failures, errors or skips**, across matching-source
runs. Android `:apps:android:compileLocalTestingKotlin` and desktop
`:apps:desktop:compileKotlin` passed.

Relevant sources are `RoomSelfOwnedDevicePairings`, `RoomSelfOwnedDeviceAdmissions`,
`AndroidSelfOwnedInstallationLifetime`, `AndroidLocalCompanyDeviceAdmissions` and
`initialDeviceAdmissionCensusDataMatches`. Inputs are frozen in
`qa/pos/original-admission-native-supporting-v1.0.2.json`,
`qa/pos/initial-admission-after-withdrawal-supporting-v1.json` and
`qa/pos/initial-admission-census-data-supporting-v1.json`.

## Preserved failures and limits

Earlier supporting IAD02 expectations incorrectly treated an unused approval as
fresh privileged authority after native reopening. Actual refusal was
`AUTHENTICATION_REFUSED`: reopening creates a fresh native issuer context. Separate
v1.0.2 preserves the original DATA and requires no new effects; no authority guard
was relaxed. Old inputs and failed results remain preserved. The earlier IAD03
preparation and consumption failures remain separate from its final passing result.

The native fixtures use Linux SOFTWARE custody and actual native/SDK/Room services.
They do not establish hardware-key, installed-platform, TCP packet-loss, whole
ODA/RDAW campaign or owner acceptance. IAD01 discards a settled service reply; it is
not a network cut. Controlled DATA/workflow checks retain their own limits.
Prerequisite qualification [#259](https://github.com/ukkera/kmp-apps/issues/259) and
[#264](https://github.com/ukkera/kmp-apps/issues/264) remains separately open.

Official P2pKit [#560](https://github.com/p2pKit/P2pKit/issues/560) is now closed and
rc13 provides same-Host complete-store reload. POS adoption and the unchanged genuine
two-Client withdrawal/readmission scenario remain [#266](https://github.com/ukkera/kmp-apps/issues/266)
and [#359](https://github.com/ukkera/kmp-apps/issues/359); vendor closure is not a POS
pass. Historical post-partition `NotConnected` remains unproven and separate.
Delivered installers predate this increment.
