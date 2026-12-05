# Inputs, ambiguities and isolation

Design basis: owner directive dated 24 October 2026; original archive manifest dated 24 October; original acceptance revision 1.2, architecture 3.2, operations 1.2, company policy/catalog 1.1, quality plan 1.0; explicitly assigned public physical-observation v1 and protected-read v1.1 contracts. Latest assigned task supplies intended observable first-employee shortcut behavior. It supplies no implementation algorithm.

The following requirements-only clarification arrived from lead `/root` during design and is retained verbatim:

> Requirements clarification only: no central registration service, company credentials or authenticated offline package has been supplied for this session. Do NOT assume these fixtures exist, label synthetic preprovisioning genuine registration, or silently defer the local part of setup. Intended limited candidate offers an explicit NEW native-local company choice with separately authenticated company head and branch employee; it must never impersonate joining/recovering an existing/centrally registered company. Treat whether this is an approved deployment trust-origin equivalent to original §7 as an explicit unresolved applicability gate, not an invented acceptance. Design later workflow cases conditional on a genuinely established original company/device trust fixture and keep blank-first-install/trust provenance a distinct BLOCKED-until-qualified case. Reject asserted/unsigned/wrong-scope authority regardless. Continue other requirements-grounded concrete cases without waiting; record this exact clarification in your inputs, no source access.

The assigned shortcut behavior is retained as an additional observable input:

> OPTIONAL first-employee permission shortcuts: no default grants; preview named branch-scoped OWN_ONLY actions/verbs; each monetary grant requires an explicit finite ceiling or explicit no-ceiling selection; zero is zero; existing narrower or deny grants are not overwritten/widened; adding selections invalidates prior review consent; final company-head approval/install remains explicit and distinct from employee sign-in.

## Decisions requiring requirements/qualification input

| Gate | Exact ambiguity or missing fact | Owner and consequence |
| --- | --- | --- |
| ALCR-TQ-01 | Original company setup §7, architecture §6 and blueprint §1 require authenticated initial trust. The NEW native-local company choice is intended, but whether its trust origin is an approved equivalent has not been decided and no credentials/package/service were supplied. | Company/deployment owner via lead. Blank-install provenance remains BLOCKED UNTIL QUALIFIED. Merely entering a company-head name or generating a local administrator is insufficient. Joining/recovering an existing company requires its authenticated evidence. |
| ALCR-A-02 | Exact public permission/query/command names and registered protocol versions are not supplied. Original blueprint §6 names candidate procedures, not current API names. | Public contract owner via lead supplies names only. Case business-action labels are binding observable intents; executor maps names and versions before running. Missing protected production path is BLOCKED/FAIL, never a mocked substitute. |
| ALCR-A-03 | Amount basis of any first-employee shortcut (gross payable, actual tender amount, opening float, closing count) must be named in the preview. This packet tests each independently named action at the amount explicitly shown in its fixture; it does not infer one generic ceiling for every verb. | Company policy/public UX owner. Ambiguous ceiling basis blocks that action's boundary qualification; unrelated valid actions continue. Omitted/no-ceiling/zero remain distinct regardless. |
| ALCR-A-04 | Credential length, throttle count/window, renewable session duration and field/page byte limits are configuration contracts, not fixed business constants. | Auth/transport public contract owner. Bind a versioned qualification configuration before the lead freezes/runs the affected boundary variants. Missing values remain blocked; executors cannot select values afterwards to fit code. Test boundaries against the declared values. A 15-minute token is only an original illustrative default. |
| ALCR-A-05 | Native-local receipt representation must distinguish financial document commitment from unresolved Egyptian fiscal applicability. No launch legal identity, fiscal credentials or regulator qualification is supplied. | Launch company/fiscal owner. Arithmetic uses an illustrative 14% fixture, never a statement of Egyptian classification or compliance. A committed receipt must not assert regulator acceptance without evidence. |
| ALCR-A-06 | Named Android devices, minimum OS/ABIs, foreground-service/battery policies and physical printer/scanner/drawer models are unspecified. | Lead/qualification owner records a concrete profile before execution. Unexecuted devices and hardware remain unverified. |

## Exact content-read paths

All paths are relative to `/root/projects/ukkera/kmp-apps-pos/`:

1. `qa/pos/AGENTS.md`
2. `qa/pos/requirements/OWNER-DIRECTIVE.md`
3. `qa/pos/requirements/original-manifest.json`
4. `qa/pos/contracts/LOCAL-PHYSICAL-OBSERVATION-BEHAVIOR-v1.md`
5. `qa/pos/contracts/LOCAL-READ-PUBLIC-BEHAVIOR-v1.1.md`
6. `qa/pos/requirements/original/POS_ACCEPTANCE_SCENARIOS.md`
7. `qa/pos/requirements/original/POS_COMPANY_POLICIES_AND_CATALOG.md`
8. `qa/pos/requirements/original/POS_TEST_AND_QUALITY_PLAN.md`
9. `qa/pos/requirements/original/POS_TEST_TRACEABILITY.csv`
10. `qa/pos/requirements/original/POS_OPERATIONAL_SPECIFICATION.md`
11. `qa/pos/requirements/original/POS_PRODUCTION_ARCHITECTURE_PROPOSAL.md`
12. `qa/pos/requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md`
13. `qa/pos/requirements/original/POS_OPEN_DECISIONS_REVIEW.md`

`rg --files qa/pos/requirements/original` enumerated filenames once. That enumeration and the permitted archive manifest included the two excluded names as metadata; their content was not opened. No `BACKEND_ARCHITECTURE_REVIEW.md` or `backend-review/generator-verification.json` content was read. All other reads/writes are confined to the designer's own `qa/pos/designs/android-local-checkout-readiness-v1/` output and are recorded by `packet-index.json` after creation.

Isolation is instruction-enforced, not an OS sandbox. I did not inspect application source/diffs, implementations, tests, runtime status, existing evidence/logs, source mirrors, root/app handoffs, later plan-review documents, other designs/freezes, or `designs/food-before-start-restoration-v1`. I did not use Git, network, dependencies, a build, application/test execution, central work, or delegation. Expected arithmetic and assertions were derived from the listed requirements and synthetic fixtures. The lead's clarification describes intended behavior only. No runtime acceptance claim is made.
