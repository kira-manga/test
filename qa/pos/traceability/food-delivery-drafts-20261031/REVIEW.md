# DELIVERY review conclusions

## Shared production source

The bounded UI, store/catalog and gateway integration was reviewed separately.
Three concrete defects were corrected before the focused verification checkpoint:

- **Malformed Unicode in UI:** strict encoding throws `CharacterCodingException`.
  Both delivery validation and the common editor input bound now reject that exact
  exception without replacing or normalizing valid input.
- **Malformed escaped Unicode at Master codec input:** ASCII JSON can contain an
  unpaired surrogate escape. The new details validator now converts the strict
  encoding exception into ordinary invalid-input rejection; the existing codec
  boundary sanitizes it. Valid literal Unicode is unchanged.
- **Generic pending-card disclosure:** the immutable intake summary formerly
  reached ordinary saved-operation cards. The shared card projection now omits
  FOOD_CREATE_DRAFT summaries while keeping title/identity/status/recovery and
  explicit owner-private review of the complete original. No canonical request,
  journal summary, input digest or recovery identity is erased.

Review accepted conditional metadata, exact order/revision correlations, legacy
omission/strict decoding, literal-original and Add preservation, no label/task
metadata leakage and independent fresh DELIVERY guards. The optional owner read
narrows fresh financial-page forms only, preserves financial body/recovery and
propagates cancellation. No remaining bounded source must-fix was identified;
source review is not runtime or whole-feature acceptance.

## Preserved first regression failure

The first gateway checkpoint executed **94 PASS / 1 FAIL**, then stopped before
sales-store/UI tests and Android/Desktop compilation. EFD-02's old harness asserted
an exhaustive three-channel set; the new form also offers DELIVERY.

Independent comparison with unchanged `food-empty-check-v1` found this was a
harness overconstraint: EFD-02 exercises each of three chosen positive fixtures;
EFD-03 explicitly says DELIVERY is outside that increment, not universally
unsupported. The single harness correction now requires all three original
choices without inventing an exclusion. Unsupported-mode rejection, exact fixture
values, no-operation/effect assertions and frozen files remain unchanged. DELIVERY
still requires its own expectations. The initial failure is not relabelled as pass.

## New harness and execution

The five store/gateway and four common UI harness files received separate source
review against the unchanged freeze before execution. Constructor/display inputs,
client journals and scripted replies are explicitly bounded; no accepting writer,
invented original/history or Master refusal code was introduced. V06 comparison
coordinates were aligned so unrelated order mismatches could not mask refusal of
inapplicable metadata. A non-delivery explicit-null input assertion not prescribed
by the freeze was removed before execution; canonical omission, present-object
refusal and DELIVERY absent/null attempts were preserved.

The coordinated run recorded **234 PASS / 1 FAIL**. The failure occurred at V29:
the existing immutable intent constructor strictly encodes its scalar text and
rejects a lone surrogate before gateway staging. The harness constructed that
intent outside its refusal assertion. V30–V34 were not observed by the aborted
loop and were not counted as passing variants from that run.

Independent review of D03 confirmed that it requires invalid Unicode rejection
before staging, not constructibility or an invented `NotStaged` envelope. Only
the six exact V29–V34 attempts were rebound to the constructor's narrow
`CharacterCodingException` refusal. Exact raw tokens/single code units, all
34 attempts and zero journal/read/lookup/dispatch assertions remain. Other 28
blocks and all other methods are unchanged. No production change was justified
or made to accommodate this failure; frozen expectations were not altered.

The focused corrected gateway run passed all 11 methods. Together with unchanged
compatible results, **36 DELIVERY supporting methods + 199 regressions passed**,
zero final failures/errors/skips. Android gateway/application and Desktop source
compilation executed in the first run; the later test-only correction does not
change those production artifacts. The first failed build remains a failure.

All 33 whole cases remain NOT_RUN. Genuine Master/native history and database
transactions, admitted RPC, persisted Draft/Add/original custody, effect census,
concurrency/retry/restart/backup and installed/Apple/owner acceptance are not
established. The six constructor refusals are not direct gateway-stage or Master
refusal evidence. No Feature/Epic closure or owner-ready prototype is inferred.
