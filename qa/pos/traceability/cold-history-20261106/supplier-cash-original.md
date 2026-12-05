# Supplier CASH cold originals — bounded shared integration

Owners: [#51](https://github.com/ukkera/kmp-apps/issues/51),
[#22](https://github.com/ukkera/kmp-apps/issues/22) and
[#59](https://github.com/ukkera/kmp-apps/issues/59).
Based on `bcd885fa9e23945036f8a293c77d6d38aa18f3db`; the owning Issues link
the integrated revision. This is not complete supplier settlement or native
workflow qualification.

## Source change and review

The shared cold-history selector recognizes the exact existing supplier CASH V1
command **and** domain profile. It does not accept every PAYMENT-tagged family.
Original native sources, genuine earlier Start authorization, reserved-operation
fences, writer provenance and the installed supplier producer's exact effects
remain mandatory. No schema, RPC contract, SDK version or resource bound changed.

The supplier Start remains direct-only. Its native original still inserts exactly
two generation-one rows and no claims/jobs; the initial V1 application operation
and result remain null, not the retail Pending DTO. The source join still requires
actual supplier/cash and purchasing/receipt/invoice/payable ancestry. Finite PO
approval retains its native final-deadline witness. Missing or unsupported ancestry
and approval-bearing Starts gain no accepting fallback.

Source review found no new concrete defect in this two-file selector/documentation
delta. It covered exact domain selection, Start/native authority, effects, source
qualification and retained-owner lifetime. Review does not demonstrate a native
payout, cold restart or financial result.

## Automated verification

**Three selected JVM methods passed**, with zero failures, errors or skips:

```sh
./gradlew --offline :core:database:jvmTest \
  --tests 'com.ukkera.pos.database.independent.coldoriginalstartv1.ColdSupplierInertDataTest'
```

They bind frozen CSP-DATA-001–003: identical descriptors, all eight top-level and
29 nested one-field mismatches, repetition and inert disposal. The actual common
comparator is exercised. Candidate construction is outside rejection assertions.
These are synthetic descriptor comparisons, **not** valid native certificates,
Start authorization, supplier-domain eligibility, protected business execution or
zero-financial-effect proof. Earlier payment/refund results remain source-specific
and were not rerun unchanged.

Affected Android production compilation **passed**:

```sh
./gradlew --offline :core:database:compileAndroidMain \
  :adapters:sales-store:compileAndroidMain :adapters:catalog-store:compileAndroidMain
```

No APK was built or installed by these checks. The Android runtime harness was
not rebuilt for this selector increment; no native business case was executed.

## Remaining implementation and qualification

- Bind and execute genuine supplier source/Start/observation/application/original
  recovery through production authority and persistence, including two actual
  owner close/reopens. The frozen [CSP-001–004](../../designs/cold-original-start-v1/supplier-cash-payment-original-v1.md)
  remain UNRUN; their genuine accepted payable is a prerequisite, not fixture data
  that may be inserted as accepting authority.
- Finish required non-device native custody/owned-driver composition (#56/#57/#59).
  Do not weaken current-schema admission or impersonate another platform.
- Complete other cold families, approvals/refusals and FOOD typed current-state
  closure. FOOD selector entries alone cannot qualify payment/refund: genuine
  prior order/collection/refund sources require a non-empty ordinary FOOD_CHECK
  current census, while the cold join still requires an empty FOOD estate.
- Complete broader supplier advance/non-CASH/credit/return/claim/replacement scope
  in #22. No policy or financial side effect is inferred from this selector.
- Keep deferred runtime/device execution in #63 and owner acceptance in #61.
  Missing implementation and required non-device integration remain development
  obligations, not manual-test deferrals.

The existing 64 MiB / 256-command / 4,096-version limits remain unchanged.
G513, complete workflows and cross-platform runtime behavior remain unverified.
Central implementation and verification remain held.
