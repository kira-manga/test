# Captured supplier invoice matching display — v1

Version **SCD v1.0.0**, frozen **5 November 2026**. All execution lanes are
**NOT RUN**. This separate extension adds five requirements-based cases to the
bounded goods-only matching contract; it changes no existing matching design.

The original invoice remains `UNMATCHED_UNAPPROVED`. A recognition overlay can be
`MATCHED_RECOGNIZED` when every raw goods quantity is matched, while an unresolved
charge still makes `settlementEligible` false. A present zero-value charge is an
unresolved charge. Conversely, a zero-priced goods remainder requires
`PARTIALLY_MATCHED_RECOGNIZED` despite zero unmatched money.

| Case | Frozen boundary | Primary layer |
| --- | --- | --- |
| SCD-01 | Full goods; positive unresolved charge | Supporting projection |
| SCD-02 | Full goods; present zero-value unresolved charge | Supporting projection |
| SCD-03 | Partial zero-priced goods; zero unmatched money | Supporting projection |
| SCD-04 | Authorized cost view versus cost-redacted view | Supporting projection/access |
| SCD-05 | Actual Master, durable matching, read authority and recovery | Required non-device integration |

Read [cases.md](cases.md) with [fixtures.json](fixtures.json) and the frozen
requirement bindings in [source-manifest.json](source-manifest.json). Fixture
labels describe observable semantics, not proposed wire types or application
fields. Posted EGP amounts are exact integer minor-unit strings; quantities are
exact whole base units. Payment and remaining-due quantities have no defined
meaning here: those fields are amounts, while goods quantities are specified
separately. All payments, credits and reservations start at zero, so these cases
assume no permission or company policy allowing payment of a disputed invoice.

| Execution lane | Required scope | Initial result |
| --- | --- | --- |
| Supporting projection | SCD-01–04; valid and contradictory fixture variants | NOT RUN |
| Genuine non-device Master/persistence | SCD-05, carrying SCD-01–04 assertions through actual production services, SQLite persistence and protected local communication | NOT RUN |
| Native/runtime | Valid fixtures and visibility/recovery steps on Windows, macOS, Android, iPhone and iPad, each as Master and Client where applicable | NOT RUN |
| Owner acceptance | Installed matching workflow, original preservation and visible cost boundaries on the owner's supported platform/device profiles | NOT RUN |

Supporting projection results cannot establish Master authority, a durable
transaction, native storage, transport behavior or owner acceptance. Native and
owner execution are separate campaigns under `OWNER-DEVICE-VERIFICATION.md`;
required non-device integration cannot be moved into those campaigns. Each future
record must name the tested revision, production route/driver, platform and minimum
OS, role, network profile, observed outcome and evidence. Minimum OS versions and
device models are not supplied by these requirements and must be recorded before
their execution; no platform is waived.

The frozen inputs, actions, assertions and expected results must remain unchanged
during execution wiring. Corrections require a separately versioned,
requirements-derived rationale that preserves this version. An executor may bind
actual positive storage heads and a documented public representation without
substituting domain counters or changing the expected business values. There is
no invented service acceptance, charge resolution, variance approval, no-PO
approval or uncontested-payment rule, and no positive eligibility case based only
on necessary conditions. No conflict was found between the cited original
requirements and these bounded assertions; a later conflict must be reported.
