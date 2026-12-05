# Shared client cleanup — 29 October 2026

**#50 / Feature #14 / Epic #3: bounded correction integrated and source-reviewed;
affected compilation passed. Failure-path integration remains NOT_RUN.**

## Change and review

`LocalEndpointBranchGateway.close()` now completes local session retirement and
cancels client-owned work even if a physical-lifetime denial throws.
`closeAndAwait()` waits for that work in a noncancellable `finally` before its
caller can release the credential and intent journals. A failed cleanup still
throws; it is not converted to successful revocation or confirmed native closure.

Separate source review checked denial ordering, repeated/concurrent close,
`EndpointSession.end()` and journal ownership. The correction retains synchronous
negative denial and adds no master shutdown, credential mutation, financial action
or deletion/relabeling of unresolved operation evidence. All changed logic is in
`commonMain`; platform behavior is not duplicated.

This closes one source-review finding, not the development acceptance of #50.
Current-policy narrowing, actual attachment replacement, connection-loss handling
during replacement and captured asynchronous result identity remain unfinished.

## Actual verification

The following production targets compiled successfully using the existing local
compilation runner, offline and without the build cache:

```sh
python3 -B tools/compile_local.py --offline --no-build-cache \
  :adapters:app-gateway:compileKotlinJvm \
  :apps:android:compileLocalTestingKotlin :apps:desktop:compileKotlin
```

The runner completed with `PASS_LOCAL_COMPILE_ONLY_NOT_ACCEPTANCE`, no recorded
failures and identical before/after source fingerprints. The exact changed source
and useful verification identifiers are in [EVIDENCE.json](EVIDENCE.json).

**No unit, integration, fault-injection, installed-device or owner test was run for
this correction.** The frozen session cases remain unchanged and unexecuted.
Compilation is not proof of exception/race behavior, durable journal recovery,
admitted RPC, continued service to another client, or iOS execution. Required
production-fixture and session automation remains under #42/#49/#50/#59.
No Issue closure, current owner-ready build or central authorization is claimed.
