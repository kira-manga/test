# Company activity publication — frozen slice mapping

Frozen design: `company-activity-publication-v1-design-1`.
Freeze: `4445f94aa6abbeeab1f5461726de87aa4f6b10e2fc94ad8d1cebff2d1f69f041`.

The table identifies only the bounded public codec/proposal assertions wired on JVM.
Actual execution results are separate in `README.md` and `RESULTS.csv`.
All 27 whole CAP cases remain NOT_RUN/unqualified; no native or business effects
are inferred from unit results. Original 141 scenarios remain required.

| Case | Exact method | Bound inputs/observations, bounded scope |
| --- | --- | --- |
| CAP001 | cap001AllSixteenFrozenSetsAndSixtyFiveInsertionOrders | S-00…S-15 literal content, 16 literal decodes, 65 distinct insertion-order encoder inputs; explicit fields and 16 representation count. |
| CAP002 | cap002ExplicitEmptyAndOtherCompanyStaySeparateAsData | G-EMPTY/G-CLOTHING/G-FOOD data and company separation; omitted activities raw-domain/envelope refusals. No bound C1 owner review is constructed. |
| CAP003 | cap003FrozenInvalidActivityValuesTypesAndDuplicateArraysRefuse | Seven invalid enum strings, both duplicate arrays, null/scalar/object/number/[null]/[1] types; domain plus byte/string envelope decoders; valid golden decode retention. |
| CAP004 | cap004RequiredFieldsDuplicateKeysAndExtraFieldsRefuse | Seven definition/company and three envelope required paths: omit/null/wrong type/equal duplicate/conflicting duplicate. Conflicts use alternate valid same-type fixture values. Extra enabled/branchId/approved at the three containers; explicit empty/revision 0 positive. |
| CAP005 | cap005FrozenUuidAndRevisionGrammarPreservesExactValues | Nine invalid UUID strings and six wrong types at four inner identity paths and signing key; public DomainId refusal. Additional lowercase canonical UUID at each path, exact domain/envelope re-encoding. All four valid decimal revisions and all thirteen invalid revision strings/six wrong types; negative typed Revision refuses. |
| CAP006 | cap006NoncanonicalDefinitionsAndExactDomainPrefixRefuse | All ten outer-key pair swaps, nested company order, both reversed activity arrays, space/LF, equivalent UUID/enum ASCII escapes, definition/content BOM, content LF/NUL/second-object suffix, missing domain/missing LF/CRLF/doubled LF/literal backslash-n. Prefix byte count 35. |
| CAP007 | cap007RawMalformedUtf8AndInvalidStringsRefuseWithoutRepair | Six raw UTF-8 hex sequences × publication/company/activity byte positions × domain/envelope byte endpoints = 36 raw malformed inputs. High/low-surrogate/NUL/control escapes and literal NUL/control at required identity/enum/key fields. Representable typed DomainId/enum-name and signed-envelope string refusals. |
| CAP008 | cap008FrozenIndependentSizeVectorsRefuseButGuardOrderIsUnbound | G-MAX 319/354/534-byte positives and seven frozen invalid size recipes: three padded content, three padded envelope, wide 50,436-byte envelope. Exact input lengths and generic refusal only. |
| CAP009 | cap009PublicProposalDescribesOnlyItsOwnCanonicalRecord | G-CLOTHING matching public proposal and six canonically altered organization/company/publication/profile/revision/activity descriptive proposals with their own exact fields/content. These are not original-review rejection assertions. |
| CAP010 | cap010ActivityWrongDomainAndPublicProposalPrefixRefuseOnly | Activity under literal SKU/recipe prefixes refuses the activity decoder; activity-domain bytes under SKU/recipe public proposal kinds refuse prefix validation. No invented genuine legacy or native signature fixture. |
| CAP011 | cap011FrozenSyntaxEnvelopesAndSignatureMutations | Five literal syntax envelopes through byte/string decode and re-encode, all frozen byte counts, all three envelope-key swaps, space/LF/BOM/suffix mutations, seven signature string syntax variants, null/number/omission and typed invalid signature strings. Related definition/key/duplicate/extra mutations are in CAP004–007. |
| CAP011 | cap011RefusalOnlyVerifierReceivesExactFrozenContent | Five literal syntax envelopes: recording callback returns false only; one invocation, exact company/key/copied canonical bytes/signature and propagated false. Forwarding/control flow only, not crypto authority. |
| CAP027 | cap027CallerAndReturnedCollectionsKeepFrozenRecordsStable | M-CLOTHING/M-EMPTY/M-ALL caller-after values. Three fresh caller variants plus four returned collection sources × clear/add/remove × three fixtures = 39 fresh record groups. Constructed and literal-decoded publication/envelope fields, exact bytes, pre/post equality and captured hashes, original/comparison map/set lookups and descriptive proposal snapshots. Returned mutation may refuse or touch detached data. |
| CAP027 | cap027PublicProposalContentCopiesAreDetached | Three frozen M goldens × caller byte-array/returned copied-byte mutation = six fresh public proposals, literal content fields and captured digest stability. Not native review/signing. |

## Remaining UNBOUND observations

- Every CAP009 original-owner action/review/output context refusal remains UNBOUND, including canonical-but-wrong organization/company/publication/profile/domain/revision/activity content and signing-key/output binding. The genuine owner creates action/output instances; none is fabricated or reached via reflection/friendship.
- CAP002 valid C2 requested as C1 at an owner-bound boundary remains UNBOUND.
- CAP008 size guard ordering, before-parser/native/signature-work observation, bounded resource effects and actual committed business deltas remain UNBOUND. Generic refusals of already-invalid padded bytes cannot prove those facts or valid exact-cap acceptance.
- CAP010 genuine valid legacy SKU/recipe opposite direction, founding/installation decoding, unchanged legacy meaning/bytes, and separately authenticated wrong-domain signatures remain UNBOUND. No valid independently frozen legacy/native fixtures were supplied to this executor.
- CAP011 known-invalid cryptographic signature rejection through an actual verifying/authenticated boundary remains UNBOUND. A callback returning false does not verify Ed25519 or qualify original native key/endorsement.
- CAP027 genuine native original review/signing/retention after caller/returned collection changes remains UNBOUND. Public proposal content snapshots are requests only.
- CAP012–026, every required native/persistence/restart/recovery/UI/platform/physical/business-state observation, central-held work and owner acceptance remain NOT_RUN. No broader profile, branch activation, employee/sale authority, kitchen or FOOD workflow acceptance is inferred.
