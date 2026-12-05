# Frozen authentication/storage execution binding, v1

Executor `/root/authentication_storage_executor`; designer
`/root/authentication_storage_test_design`; authentication/storage implementers
`/root/independent_review` and `/root`. Original design freeze SHA-256:
`b866af0f2e05499bedd2ab17ac5c39e2f7c933cf980be2f97fdd75bd8b54c09e`.

This is bounded L0 wiring of fixed numeric/profile portions of LATS-04, LATS-10,
LATS-21 and LATS-22. The fixture, values, assertions and omissions are serialized
in `BINDING-MAPPING.json` before execution; `FREEZE.json` locks that mapping and
the harness/runner bytes. Expectation values come from the frozen specification.
No original or frozen design member is changed.

Only public production Kotlin classes are called. There is no accepting provider,
fake verifier, Room connection, database provisioning, transaction callback,
friend compilation, custom classloader, reflective access, native adapter,
central work or network/dependency retrieval. The pure reducer receives MISMATCH
to exercise the fixed numeric rule; this cannot establish genuine credential
verification, paired durable storage or an authenticated completion. No MATCH
input is supplied. The maximum-size envelope is an inert structural carrier;
its bytes are not a valid private typed payload or authenticated ciphertext.

Current security/types source bytes and modes are compared with the lead's
guarded local-only run `20261027T180721.115210Z`, source manifest
`75a5f3243cdd3636a63f848ae6e96f321803cb18ac333176dc364eaf65ee9bce`.
Its successful task graph observed both modules' compilation/jar tasks as
UP-TO-DATE. Current jar entries must equal the compiler output directories;
the newly hashed jars are copied into the assigned private workspace before
the harness run. This is reuse of guarded build outputs, not a clean rebuild.
The historical run did not archive jar hashes; that limit is recorded.
Source/dependency/jar hashes are checked again after execution.

Revision 17 remains the exact protected fixture input for all ten profiles.
If a public binding rejects it, its acceptance slice is FAIL_SLICE. Related
payload/envelope guard slices remain unwired for that profile; there is no
substitution of immutable revision 0 or approval revision 0/1. A separately
approved independent contract clarification is required before those variants.

All complete-case and original-scenario passes remain zero. L2 storage,
L3 RPC, L4 installed application and L6 native/hardware checks remain NOT_RUN.
Every omitted matrix is explicit in the mapping and execution report. Frozen
LATS-23 AAD vectors and cryptographic substitution tests require P-09/AM-07;
the harness does not infer a golden AAD encoding from production source.

From `/root/projects/ukkera/kmp-apps-pos`, preparation and the one explicitly
granted bounded execution are:

```sh
python3 qa/pos/wiring/local-authentication-storage-v1/binding-v1/execute_l0.py freeze
python3 qa/pos/wiring/local-authentication-storage-v1/binding-v1/execute_l0.py execute
```

Each Java phase has maximum heap 256 MiB, metaspace 128 MiB and a 60-second
timeout. Compiler artifacts are already cached and pinned. Actual command arrays,
phase results, source/jar manifests and per-assertion observations go to a fresh
`apps/pos/.workspace/authentication-storage-execution-20261027/run-*` directory.
The separate execution register is written next to this binding. A failed setup
or compile is retained and never reported as case execution.
