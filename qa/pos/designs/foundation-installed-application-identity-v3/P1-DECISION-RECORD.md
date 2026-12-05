# P1 decision record — iOS same-team same-bundle-ID update/replacement

**Decision ID:** P1
**Status:** `PENDING_LEAD_OWNER_CONFIRMATION` — no policy has been chosen.
**Owner:** lead/owner for the local signing trust boundary.
**Affected design:** `foundation-installed-application-identity-v3`
**Affected surface:** iOS identity-bearing acceptance only.
**Runtime status:** NOT RUN.

## 1. Exact question

> Is a **same-team, same-bundle-ID** build of the installed iOS app — an
> update/replacement that automatically has the same App ID keychain access
> group — inside the accepted local signing trust boundary?

The question is about the build that replaces the installed app. It is **not**
about a same-team app with a different bundle ID that the deployment explicitly
grants the App ID keychain access group: that app fails the observed bundle
comparison and is refused by the profile (`REFUSE_IDENTITY_MISMATCH`). It is also
not about App Store/MDM installation trust, App Attest, key custody, device
admission, employee authentication, Master authority or SDK peer identity.

## 2. Why this is the actual residual

Apple documents that an app ID is formed from the App ID prefix and bundle ID and
is the app's default keychain access group. An app is always in its own group. A
different app signed by the same team can be added to that group through the
`keychain-access-groups` entitlement; such an app normally has a different bundle
ID, and this profile rejects it by bundle comparison. The remaining accepted
same-team case is a build with the same bundle ID. It automatically has the same
app ID group, passes the bundle comparison, and can read the marker and use the
group-scoped key. On iOS this is an update/replacement of the same installed app.

No public iOS API exposes the running app's Team ID, App ID prefix, entitlement
list or signer at runtime. The profile therefore cannot prove runtime exclusivity
against a same-team same-bundle-ID replacement; it can only prove the App ID
group membership and the separate key possession. P1 is the owner decision about
that unavoidable signing/deployment trust boundary.

## 3. Options

### Option A — YES

Accept the bounded iOS profile for same-team same-bundle-ID updates/replacements.
The signing account, certificate/provisioning control and deployment process are
treated as part of the local trust boundary. This is the same class of
signing-key/deployment trust used by Windows publisher updates and macOS Team ID
updates.

Effects if YES:
- `IOS_ACTIVE_APP_V1` may be accepted with the exact §3 obligations of
  `IOS-ADJUDICATION.md` (bundle match, explicit App ID group marker read, exact
  `agrp`/value, separate key proof).
- The residual is explicit: no public API proves exclusivity against a
  same-team same-bundle-ID replacement; compromise of the signing account is
  outside the app's observable threat model.
- Native implementation is still required (E3-028, E3-009/010) and remains
  NOT RUN.

### Option B — NO

Reject the same-team same-bundle-ID replacement as outside the accepted trust
boundary. No public local iOS identity profile can then prove the required
exclusivity.

Effects if NO:
- iOS identity-bearing preparation remains unresolved; the iOS factory must
  refuse identity claims, not silently accept a weaker profile.
- iOS Master-while-active identity and iOS Client identity admission are
  unresolved. This is a product/deployment consequence for the iOS role scope;
  it does not justify inventing a private API, a spoofed Team ID, a hidden
  server lease or a permissive fallback.
- The rest of E3-008 (Windows, macOS, Android, V2 framing/preparation/signing)
  remains independently specified.
- Deployment may isolate each deployment to a controlled Apple team and signing
  process, but that is an operational control, not runtime proof.

## 4. What P1 does not decide

- Windows package trust (`OS_INSTALL_SIGNATURE_AND_TRUSTED_ROOT`).
- The macOS `anchor apple generic` requirement and self-signed negative.
- App Attest mandatory/optional status (it is not mandatory).
- Key custody, protection, availability, rotation or recovery.
- Device admission, employee authentication, permissions, Master authority or
  SDK peer identity.
- The V2 wire format, legacy Android bytes, AAD, history formats 2–6 or SDK
  association.
- The right to use a locally trusted self-signed Windows package; that is inside
  the Windows install trust boundary by definition, not P1.

## 5. Affected cases and expectations while pending

| Case | Current expected |
| --- | --- |
| E3-008-011 active app with marker/key | `REFUSE_POLICY_PENDING` (conditional accept only if P1=YES) |
| E3-008-012 marker/read success | `REFUSE_POLICY_PENDING` for the positive observation; hard errors unchanged |
| E3-008-014 same-bundle replacement | `REFUSE_POLICY_PENDING`; different-bundle explicit grant is `REFUSE_IDENTITY_MISMATCH` regardless of P1 |
| E3-008-015 restart/update | `REFUSE_POLICY_PENDING` on identity acceptance; observations still checked |
| E3-008-016/033 same-device restore | `REFUSE_POLICY_PENDING` only when marker/key/coordinates revalidate; key-proof-absent is `REFUSE_UNRESOLVED` |
| E3-008-023 identity-changing transitions | P1 does not change the identity-changing classification |
| E3-008-024 DATA cannot manufacture authority | iOS DATA without marker/key is refused; with all proof still `REFUSE_POLICY_PENDING` |
| E3-008-036 P1 policy oracle | `PENDING_LEAD_OWNER_CONFIRMATION`; no accept claim |

## 6. Minimal answer requested from the owner

A single recorded answer is sufficient:

- **YES** — accept the same-team same-bundle-ID update/replacement boundary,
  with the exact marker/key obligations and residual stated in
  `IOS-ADJUDICATION.md`; or
- **NO** — reject it; iOS identity-bearing preparation remains unresolved.

No schema, vector, wire-format or code change is needed to answer P1. The answer
must be recorded in this file (and the tracking issue) before iOS identity-bearing
acceptance is claimed. Until then the design and all cases remain PENDING/NOT
RUN.

## 7. Current record

```
status: PENDING_LEAD_OWNER_CONFIRMATION
answer: (none)
answered_by: (none)
answered_at: (none)
```

The design intentionally does not recommend an answer. The earlier v2
recommendation of YES is withdrawn as a policy recommendation because the v2
question was mis-scoped to a different-bundle explicit grant that the profile
actually rejects.
