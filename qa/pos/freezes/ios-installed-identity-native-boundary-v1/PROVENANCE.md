# Provenance — iOS installed identity native boundary v1

- Freeze: `ios-installed-identity-native-boundary-v1`
- Frozen at: 2026-11-09
- Designer: independent test sub-agent
- Implementer of production change: root (separate actor; not the designer)
- Executor: independent test sub-agent for controlled common/JVM; root for actual Apple runner
- Freeze commit: this commit (recorded in the executor report by `git rev-parse HEAD`)

## Permitted design inputs actually read

| Input | SHA-256 |
| --- | --- |
| `AGENTS.md` | `14ae27c2c00f85867791983672fe9d5d76741aa8cdd00dfb9b6d2a373cb65892` |
| `qa/pos/AGENTS.md` | `3f7f4be4a9016b273c4c0325f5b8a40dda0f3334851124ed357b39bc1faa5f37` |
| `qa/pos/requirements/OWNER-DIRECTIVE.md` | `57944df26ae7823f4cc95cefe07eaa2247ce46f04ac1f0a4078455972ef4649d` |
| `qa/pos/requirements/OWNER-DEVICE-VERIFICATION.md` | `1d058909053c1aa4841cc79415f42664d48034d648989e2f2f21dcd2c269842e` |
| `qa/pos/requirements/original-manifest.json` | `526024d836052fdb9afc65c0bfd5386f4321844abfebbdac2de9b44578a31cf8` |
| `qa/pos/requirements/original/POS_PRODUCTION_ARCHITECTURE_PROPOSAL.md` | `3ebcb32ffa8a7bd2f50911471efe44067293193c6350ef53744ef6c00768744d` |
| `qa/pos/requirements/original/POS_TECHNOLOGY_AND_LIBRARY_GUIDE.md` | `a93c23e7a3c152e7ab16d3a00c5a337aa9af1c7dd5256f893610e7040e9ef6ba` |
| `qa/pos/requirements/original/POS_TEST_AND_QUALITY_PLAN.md` | `5a5b945435ef939ecc33c4e18c92bf1b92b8f67536807df9ccf25768527458ee` |
| `qa/pos/requirements/original/POS_AGENT_TASKS.md` | `3d8455880262eb0653e87c5e46872336f9ac637b52691c52868e0d30ab9cc57c` |
| `qa/pos/requirements/original/POS_ACCEPTANCE_SCENARIOS.md` | `7200e4c06b0b1e045dd06deb0db99cc88383a05d9413fe10f415c98cfea1023b` |
| `qa/pos/requirements/original/POS_IMPLEMENTATION_PLAN.md` | `d7dbebeb496e9489927d360ab483e8a684e5e325a3bf76fc20b4dcb59ab7fcfb` |
| `qa/pos/requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md` | `0c847fab4cb9f84bf6b247e25ec56282f35a8ca19d4ea88981b210fe2b931b61` |
| `qa/pos/requirements/original/POS_OPERATIONAL_SPECIFICATION.md` | `51b27996aea30fd61514e2fb58bc568e489d45c30541c166d0015d4d93412530` |

The excluded `qa/pos/requirements/original/BACKEND_ARCHITECTURE_REVIEW.md` and
`qa/pos/requirements/original/backend-review/generator-verification.json` were not read.

## Design isolation attestation

The freeze files were written and committed before any application source, implementation
diff, build log, implementation-derived test, implementation review or existing execution
evidence was read. No application code was executed during design.

Before the freeze commit, the designer listed directory names only under `qa/pos/designs`,
`qa/pos/freezes` and `qa/pos/wiring` to avoid output-name collisions. No contents of those
design, freeze or wiring files were read. Git log subjects were visible; they were not used
to derive any expected result. The only behavioural inputs used are the allowed requirements,
the owner's directive and the explicit behaviour contract quoted in the assignment.

## Execution plan and limits

- Wire all frozen cases as new test files in the existing common/JVM test source set, using a
  controlled native-observation provider. Old frozen tests are preserved.
- Add an iOS simulator native negative test only if an existing iOS test target can accept a
  new test file without build-configuration changes. It is expected to be `NOT RUN` here and
  is not native signing proof.
- Run at most one focused gated JVM task with `max-workers=2`, JDK 21 and the normal POS
  project lock. Record command, revision, counts, failures and limitations.
- No production code edits, build-configuration edits, pushes, GitHub changes, releases,
  merges, deployments, live migrations or notifications.
- Rejected operations must be checked for absence of acceptance and side effects; controlled
  synthetic currentness is labelled as such and never described as native signing proof.
