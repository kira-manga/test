# Route-free FOOD Add — additive selection binding correction 1

Status: **FROZEN_NOT_RUN**. This supplements version 2 without editing any version 2
file, hash, expectation or earlier outcome. The correction fixes only the positive
selection fixture's commercial-line anchors.

The original `firstSelections`, `secondSelections` and `eightSelections` use line
IDs absent from their preparation-ID batches. They are invalid positive grouping
inputs. Their exact values are retained in [fixtures-and-bindings.json](fixtures-and-bindings.json)
as negative inputs with expected normalizing refusal and zero business effects;
they remain UNBOUND for positive workflow qualification. No refusal code or prior
execution result is invented.

The public rationale is explicit:

- [Route-free Add](../../contracts/LOCAL-FOOD-ROUTE-FREE-ADD.md), Compatibility and admission, says: “Existing selection bounds/grouping/encoding apply.”
- [Original quotation](../../contracts/FOOD-RECIPE-QUOTATION-ORIGINAL.md), Literal-original capture and economics, requires every homogeneous commercial-line anchor to be a member of the same batch.
- [Guarded Add](../../contracts/LOCAL-FOOD-GUARDED-ADD.md), Public payload fields, requires anchors to be preparation IDs in the selection batch and homogeneous members to retain the same item, recipe/version, choice, modifiers, per-serving quantity and item/seat notes.
- [Quotation wire](../../contracts/FOOD-RECIPE-QUOTATION-WIRE.md), Immutable quotation, retains raw optional defaults: null lineId and empty seatNote are omitted; itemNote stays present.

The primary corrected arrays set each selection's explicit `lineId` to its own
`portionId`. Every line is a one-member line anchored to a real batch member.
Portion IDs/order, recipe, output, modifiers, quantities and all notes are exact.
The 22,000 original batch, 28,000 later batch, 50,000 combined payable, 11,000
remaining unpaid payable after one cancellation, and 88,000/18-writes eight-portion
expectations are unchanged. All other version 2 assertions and UNBOUND gaps remain.

Two focused additional representations are frozen separately. The one-serving
raw-default fixture has `lineId: null` with the field absent from canonical bytes;
its nonempty item/seat notes stay present. The eight homogeneous servings can share
the first real member `a701` as their explicit anchor, preserving every portion and
note. First/second batches with different notes are not forcibly merged into a
commercial line. Canonical strings cover only selection arrays; no unknown command,
result, native resource or signature binding is manufactured.

For a new isolated positive run, apply the three named primary array bindings to
an in-memory copy of the immutable version 2 fixture, and preserve every other
field/assertion. Record [manifest.json](manifest.json) and base freeze hashes before
dispatch. Never rewrite a saved/pending operation or reuse its identity for corrected
bytes. Old payloads/outcomes remain exact; corrected inputs must first be staged
in an independent clean synthetic fixture. Once staged, their own exact original
request/digest/actor must survive retry and restart.

The manifest records the unchanged hashes of the six original version 2 files
and the four permitted public contract inputs. All binding inputs and assertions
are **FROZEN_NOT_RUN**. No execution outcome is claimed; native/persistence/RPC and
owner qualification remain separately unrun or UNBOUND.
