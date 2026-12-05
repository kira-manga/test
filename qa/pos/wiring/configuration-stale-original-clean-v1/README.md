# Configuration handler proposal wiring

Frozen inputs:

- [configuration-stale-original-clean-v1](../../freezes/configuration-stale-original-clean-v1/README.md):
  34 unchanged literal rows in CFG-001–CFG-017.
- [configuration-refusal-complete-v1](../../freezes/configuration-refusal-complete-v1/README.md):
  21 unchanged literal rows in CFR-001–CFR-008.

One parameterized JVM test method binds **55 fixture invocations** across these 25
public-handler groups. JUnit invocation names include the fixture ID. Execution is
**NOT_RUN** at wiring time; the 22 original and 12 extension whole-group specifications
remain **NOT_RUN**, with CFG-022 preserved as superseded historical evidence.

The test calls the actual public configuration codec and handler with a controlled
BEFORE target and synthetic interactive authorization. It compares exact request/CAS
values, the complete original requirement, result tuple and resource set. Refusals
retain the controlled target bytes and produce a Reject proposal. Successful controls
compare the proposed target's complete definition and domain revision, target key and
storage-CAS expectation.

This is bounded production-code coverage. It does not apply proposals through a copied
commit model. Resulting committed storage revisions, durable business effects, current
Master authority, native original closure, protected result release, RPC and restart
remain unbound. The unchanged fixture JSON is a test resource, never authentic custody.

Original-native integration has no qualified JVM fixture: the ordinary opener refuses
the owned history schema before opening, and genuine owned startup requires native
installation/employee/history custody. No schema guard or native ownership check is
bypassed. CFG-018–CFG-022 and CFR-009–CFR-012 are not executed by this handler test.
The original CFG-022 retirement-unsupported recovery expectation remains unchanged
historical evidence, explicitly superseded for warehouse retirement by the extension;
it is neither rewritten nor executed.

From the POS Gradle build, the focused handler selector is:

```sh
./gradlew :core:database:jvmTest --tests 'com.ukkera.pos.database.independent.configurationstaleoriginalcleanv1.ConfigurationStaleOriginalCleanHandlerSlicesTest'
```

Report the 55 fixture invocations separately from the one authored test method, along
with the tested revision, actual result and these limits. Compilation or a passing
bounded invocation cannot be reported as a whole-group/native integration pass.
