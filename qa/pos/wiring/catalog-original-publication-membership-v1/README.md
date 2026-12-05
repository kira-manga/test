# Original publication membership: bounded portable wiring

Scope: #62/#35/#51, LF-CAT-03/LF-RES-05, portable non-device work in #59.
Inputs are the unchanged
[catalog-original-publication-membership-v1 freeze](../../freezes/catalog-original-publication-membership-v1/README.md).
All ten whole frozen groups remain **NOT_RUN**. Harness wiring and compilation
are not complete-group or native acceptance.

## Inputs and selector

The JVM resource `catalog-original-publication-membership-v1.json` is a
byte-identical copy of the frozen fixture: 22,990 bytes, SHA-256
`88eacda70a0fc312a26259db5770ba029ef6cc25f0bcab91d7c0f97371b6124a`.
Its loader rejects a different size/hash/version or group partition.

Selector:
`com.ukkera.pos.security.independent.catalogoriginalpublicationmembershipv1.CatalogOriginalPublicationMembershipPortableSlicesTest`
in `:core:security:jvmTest`. Eleven methods are authored; execution is **NOT_RUN**
at wiring time. The actual source revision, environment and observed outcomes
must be recorded separately when executed. No build/test execution is claimed
by this document.

## Narrow assertion mapping

| Frozen group | Authored method suffix | Bound assertion slice only |
| --- | --- | --- |
| CPM-P01 | `inertNonemptyKnownEmptyAndUnavailableRemainDifferentData` | Frozen expected A/B descriptors, including unactivated A, survive snapshot construction; explicit empty/absent-ledger DATA and a trust object's unavailable null are distinct. Actual complete-source selection and prepared/signing filtering are not wired. |
| CPM-P02 | `realBoundedCodecsPreserveAllFrozenMembersContextAndContent` | Exact generated 0/1/256 membership roundtrips through snapshot/manifest data; 1/256 full-content records roundtrip through the existing V1 codec. Preserve supplied source sequence, identities/content and context, without specifying a native membership order or first-conflict outcome. |
| CPM-P02 | `full257MemberOverflowIsRejectedWithoutTruncation` | Snapshot, manifest and state reject 257 members. Manifest decoder rejects an actual-encoder-derived full 257-member candidate, not just an incomplete payload with a changed count. |
| CPM-P03 | `originalCopiesSurviveLaterListsAndRejectMissingMutatedOrCurrentReplacement` | Input/content/list/manifest/proof-copy conservation. Inert source constructor rejects missing A with later entries, changed original A content, and a current replacement containing later P/L. No original-cut timing or native authentication claim. |
| CPM-P04 | `originalContextAndIntentChallengeSlicesFailClosed` | Existing typed validation rejects frozen company/root/generation/frame/anchor/parent and operation/actor/payload/dependency/intent-token differences against unchanged inert originals. |
| CPM-P04 | `realProofDecoderRejectsIncoherentFrozenContextSubstitutions` | Actual proof codec rejects company/frame/anchor/parent substitutions in its own encoded inert proof. These are conservation/self-consistency checks, not canonical byte goldens. |
| CPM-P04 | `dependencyMarkerRequiresTheWholeMatchingFrameBoundMarker` | Existing dependency parser accepts the complete matching framed marker and rejects wrong frame, flag-only, digest-only, different-membership marker and bare opaque fixture bytes. Actual native dependency commitment remains unbound. |
| CPM-P05 | `applyAndRefusalTypedProofEnvelopesRetainOnlyTheSameOriginalData` | Supported purpose-2/3 DTO envelopes roundtrip the same original manifest and request/operation/actor/child/intent fields. These tags are inert envelope controls, not authentic Apply/refusal results. |
| CPM-P04 | `inertSourceHasNoTraversalAndRejectsWrongOriginalEventDimensions` | A direct source constructor cannot expose its snapshot or assert traversal; wrong child/frame/parent event dimensions reject without promoting the inert source. No synthetic successful event is supplied. |
| CPM-P06 | `oldAnchorFormatsConserveExactBytesAndKeepObservationAbsent` | Public old-format anchor 2/3/4 DATA roundtrips exact self-produced bytes, format, allocation and absent observation. Separately reading current empty/nonempty manifest DATA does not rewrite it. This is not a completed installation, historical golden or original-command hold. |
| CPM-P06 | `originalIntentBytesAndIdentitiesStayExactAcrossAbsentOuterProof` | Original intent codec preserves exact self-produced bytes and request/operation/actor/dependency/facts/resource fields through default/explicit absent outer proofs. Separate new outer capsules keep the original-intent encoding unchanged; none is retrofitted to an authentic legacy original. |

## Fixture adaptations and limits

Literal company, operation, actor and output UUIDs are retained. Neutral
organization/branch IDs and deterministic derived publication/entity/key IDs
only satisfy typed envelopes. Root/anchor/payload/parent/child/frame tokens
receive deterministic inert digest/UUID representations; generation suffixes
retain 17/18. The fixture intent token inhabits inert original-facts metadata,
not a claimed authentic native intent identity.

Proposal bytes combine the required existing publication-domain prefix, the
exact frozen content token and its opaque fixture bytes. They are not native
catalog canonical content or compatibility vectors. Completed codec records
use explicitly inert zero-filled key/signature/endorsement lengths; no key,
signature, head counters, original frame, custody controller, owner or session
is authenticated or fabricated. Only actual production writer framing is used
for portable dependency-marker candidates; no new grammar is copied here.
The P06 old-format allocation uses additional inert coordinate/digest metadata
and length-only point-shaped padding, never an authentic native allocation/key.

Whole CPM-P01 source/timing selection, CPM-P03 native output authentication,
CPM-P04 actual commitment/custody/current release authorization, and CPM-P05
genuine outcome/result/resource/five-literal-change/effect conservation are
**UNBOUND/NOT_RUN**. No mutation/claim/job count or recovery acceptance is
established from these DTO checks. CPM-P06 historical V1/anchor/intent golden
bytes, exact original result identities and missing-evidence holds are still
**UNBOUND/NOT_RUN**; its two new controls only conserve self-produced old-format
DATA bytes. No legacy goldens are invented. CPM-N07–N10 require genuine native custody, timing, recovery,
duplicate/lost reply, installed restart and independent current authority;
all remain **UNBOUND/NOT_RUN**. Central services remain held.

## P06 required hold: exact remaining boundary

The production missing-proof check is reached by
`LocalConfigurationHistoryProducer` through
`RuntimeHistoricalCommand.completedNativeBusinessPublicationsBefore()`.
Its active `RuntimeBusinessHistoryJoin` selects only the same original event
from `SelfOwnedNativeHistoryReadSession`. Missing traversal or a missing source
returns unavailable; a current snapshot and retained refusal code are not
producer inputs that can repair the original.

An actual test must supply a genuinely native-selected legacy catalog original
whose activation needs membership, then exercise current-known-empty,
current-nonempty and retained-code-only variants through the installed producer
and current protected-result release path. The command, active capture/join and
native read session have no public construction/injection route. Constructing
a replacement controller/session or promoting constructor DATA would not test
that hold. No such native fixture is supplied by this freeze or this harness;
the full P06 hold, zero effects and protected-result nondisclosure stay
**UNBOUND/NOT_RUN**, not inferred from codec conservation.
