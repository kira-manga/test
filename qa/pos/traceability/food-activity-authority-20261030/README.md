# Guarded empty FOOD drafts — source and bounded verification

30 October 2026. Scope: #14/#28/#51; automated verification: #42/#59.
Development is incomplete; owner acceptance remains separate (#61); central held.

## Integrated increment

- Shared `ACTIVITY_PROTECTED` under FOOD stock command v2 carries the existing
  empty-draft payload. Exact current RESTAURANT/CAFE branch activity is additional
  to current Master employee/session/device/operation permission, not an activation
  grant. No quotation, ingredient reservation, stock issue, kitchen or money effect
  is introduced by an empty draft.
- Current source admission includes the exact activity resource union. The genuine
  sink-bearing reread retains the selected rows, claims and earlier activation
  original. Original proof consumes literal sources, never today's configuration.
- Missing/disabled/untrusted sources yield nonrecording
  `CURRENT_SOURCE_UNAVAILABLE` after authorization/resource admission. Fresh legacy
  `CREATE_DRAFT` execution is held; old canonical originals remain recoverable.
- Current form2 stages guarded bytes; explicit legacy form1 preserves legacy bytes.
  Recovery keeps the saved version, actor, target and operation identity unchanged.
- The renderer distinguishes envelope `committed` from typed
  `food.order.draft_created`, validating saved identity, recorded revision and empty
  portions before follow-up. Malformed details give no follow-up or new operation.

Source and separate frozen-harness review completed. Final production/test sources
were unchanged during verification. Source base:
`ddc76f67aefb4721408f772d874680bd236f1464`; this commit contains the verified increment.

## Actual verification

**23 unique JVM methods passed**, no failures/errors/skips:

| Suite | Methods | What actually ran |
|---|---:|---|
| FoodActivityAuthorityFrozenGatewaySlicesTest | 8 | Form declaration, staging, exact codec vectors and saved client-data reconstruction |
| FoodActivityAuthorityFrozenRecordedSlicesTest | 9 | Direct renderer vectors only, not fabricated Master dispatch |
| FoodEmptyCheckFrozenGatewaySlicesTest | 6 | Unchanged legacy empty-check gateway compatibility |

```sh
./gradlew --no-daemon --max-workers=1 \
  :adapters:app-gateway:jvmTest \
  --tests '*FoodActivityAuthorityFrozen*' \
  --tests '*FoodEmptyCheckFrozenGatewaySlicesTest' \
  :adapters:sales-store:compileAndroidMain \
  :adapters:catalog-store:compileAndroidMain \
  :adapters:app-gateway:compileAndroidMain --offline --console=plain
```

JDK21; final test timestamps 2026-10-30T22:02:54–55Z; build exit0 in2m24s.
All three requested Android production compilation tasks executed successfully.
[Actual method outcomes](method-results.csv).

The initial run executed 17 new methods: **5 passed/12 failed**. The generic FOOD
ingress rejected form2 before the dedicated draft validator. Production dispatch
was corrected; the dedicated form/action/reference/field/permission validation and
non-draft form1 guard remain intact. Frozen inputs/assertions were not weakened;
the initial failure reports remain preserved separately.

## Frozen coverage and remaining work

[Frozen expectations](../../freezes/food-activity-authority-v1/FREEZE.md): 62 whole
case families; identifier
`f02da3ae97110bbb5a1aad59e95becf70c72c16a76d04b90d0ee51f7bd2f0ee1`.
[All 62 whole cases remain NOT_RUN](case-status.csv). Bounded observations cover
parts of FAA-054/059/060/061, not their complete variants or workflow layers.
The wrong-authoritative-revision renderer oracle and genuine original rejection
fixtures remain UNBOUND; no success is inferred for them.

Guarded quoted Add, other legacy ingress and Master kitchen/collection/payment
guards remain unfinished. BeginCollection can reserve unsent ingredients, so a
Send-only guard is insufficient. Activity activation never implies kitchen support.

Native signing/current authority, Master/Room/SQLite effects and exact original
history, admitted RPC, revocation/races/retries/process loss/restart/backup,
installed UI and Apple/native platforms remain unverified. The JVM security/throttle
fixture needs a genuine owned driver/custody/writer-frame lifecycle; changing its
opener or inventing frames cannot qualify it. Android native execution needs an
eligible running API31+ target. No Feature closure, current APK, owner-ready or
production-readiness claim is made.
