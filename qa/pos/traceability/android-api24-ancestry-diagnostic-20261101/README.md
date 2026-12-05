# Android API 24 ancestry diagnostic — 1 November 2026

Owning work: [#55](https://github.com/ukkera/kmp-apps/issues/55), Android
composition [#39](https://github.com/ukkera/kmp-apps/issues/39), automated
integration [#59](https://github.com/ukkera/kmp-apps/issues/59).

## Actual result

- The retained Android API 24 x86_64 software emulator booted successfully.
  Four unlocked/framework observations spanned **136.141 seconds**, with stable
  system-server/SystemUI identities and responsive package management. No relevant
  framework fatal/watchdog/SystemUI ANR was captured during this qualification.
- Both ordinary, data-preserving signed APK updates returned **Success**. The
  app and runtime-test packages retained their matching valid signatures.
- Exactly one existing-only native-key startup selector ran and **FAILED**:
  **one test, one JUnit failure**, no timeout. Its reported test duration was
  2.242 seconds. The ADB host exit was zero; that is not a passing test result.
- The fixed production diagnostic reported
  `stage=NO_BACKUP_LSTAT errno=2`, followed by the unchanged refusal:
  `Actual production native target open unresolved: STATE_UNCERTAIN; no replacement or fallback`.

Selector:
`AndroidApi24V1NativeKeySlicesTest#n02_n07_existingOnlyFreshProcessStartupSlice_noIndependentPreRestartIdentityComparison`.
The synthetic-only runtime-test runner was used. Normal build/runtime logs and
the actual failed instrumentation result are retained separately, not uploaded.

## Source and interpretation

The exact app/test bytes are the
[signed enrollment-diagnostic pair](../android-enrollment-diagnostic-build-20261101/README.md):
app SHA-256 `e97ca581f458b9fe9351ad2deef38a6f559b397eac8d2305b2c1fbff83a73e64`,
test SHA-256 `c16e85827426e017b8db4a6c1bb6270aa9dc6e5879385740af7955b7c170392a`.
They contain the numeric-only diagnostic from
[306bf04](https://github.com/ukkera/kmp-apps/commit/306bf0480d097ac92a77a27d46d8a4edcf9e42fb),
but predate its final two-line receipt wording correction and subsequent policy
workflow consolidation. These results do not verify those later sources.

`errno=2` is ENOENT: this particular existing no-backup ancestry lookup was
missing/unresolvable when observed. It does not establish why it was missing,
the presence/absence of original private keys, or a defect in lawful fresh setup.
**No earlier completed KEY_READY origin was established for this retained guest.**
The reader requires that origin; successful installation alone does not provide it.
This is a classified failed diagnostic, not qualified key-recovery acceptance.

No directory/key repair, replacement, reset, orphan adoption, fresh preparation,
Activity/service launch or fallback selector followed. The next useful native-key
check needs genuine explicit production preparation in a separately isolated
synthetic installation, followed by its own recorded completed-key/restart cut.
The retained failure and installation must not be overwritten to obtain a pass.

Full setup, enrollment, authentication, business/SQLite persistence, admitted RPC,
restart/recovery, API 31+ and installed UI remain unverified by this execution.
No Feature/Epic closure, full API24+ compatibility or owner-ready claim is made.
Owner acceptance remains [#61](https://github.com/ukkera/kmp-apps/issues/61);
central implementation and verification remain held.
