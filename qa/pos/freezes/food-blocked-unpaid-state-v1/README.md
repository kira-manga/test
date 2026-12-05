# Blocked unpaid FOOD drafts and additions — specification v1

Status: **READY_FOR_FREEZE candidate v1; NOT RUN**. The cases and synthetic fixtures specify
observable behavior. They are not implementation findings, executed evidence, or
a claim of positive kitchen execution support.

The 30 October owner decision allows authorized staff to save and add to an unpaid
FOOD draft when only kitchen sending support is unavailable. The saved check must
clearly remain unpaid and blocked for sending. Saving or adding does not reserve
or issue ingredients, create preparation work, or collect money. The Master still
enforces exact current activity, employee, session, admitted device, ownership,
operation permission, source, revision, quantity and pricing requirements.

## Inputs and scope

This specification adds a bounded acceptance family; it does not replace any
original or frozen expectation. Its requirements are:

| Reference | Authoritative sections used |
| --- | --- |
| [Owner local directive](../../requirements/OWNER-DIRECTIVE.md) | Local scope; mandatory test-design separation; real workflow/persistence/communication; duplicate, race, unknown-result and restart coverage |
| [Owner kitchen decision](../../requirements/OWNER-FOOD-KITCHEN-AVAILABILITY.md) | Allow blocked unpaid drafts/Add; no stock or payment from saving; sending requires kitchen support; unresolved policies |
| [Kitchen-execution contract](../../contracts/LOCAL-FOOD-KITCHEN-EXECUTION.md) | Authority and exact work; required ingress; permitted drafts and recovery; verification limits |
| [Activity-authority contract](../../contracts/LOCAL-FOOD-ACTIVITY-AUTHORITY.md) | Current authority; drafts and kitchen capability; original evidence; guarded empty-draft result/form identity; unresolved policy |
| [Guarded Add contract](../../contracts/LOCAL-FOOD-GUARDED-ADD.md) | Observable behavior; public representation and payload fields; result validation; verification boundary |
| [Original scenarios](../../requirements/original/POS_ACCEPTANCE_SCENARIOS.md) | OWN-01/02/03/07; KIT-01/02/08/12/15; STK-03/05/08; PAY-04; TAX-03/07; REL-01/03/04/08/10; UX-05/06/08 |
| [Operational specification](../../requirements/original/POS_OPERATIONAL_SPECIFICATION.md) | §§1–3, §§5–6, §11: independent states, stock timing, owner/role/revision checks, all service channels, visible unsent/unknown states |
| [Company policies/catalog](../../requirements/original/POS_COMPANY_POLICIES_AND_CATALOG.md) | §§6 and 8: authentic recipe selection; exact units; EN/AR, RTL, accessible error presentation, preserved drafts and original recovery |
| [Domain blueprint](../../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md) | §2.1, §§4.1/4.4, §§5.1–5.4: stable identities, typed outcomes, current authority, durable original results, no timeout rekey |
| [Production architecture](../../requirements/original/POS_PRODUCTION_ARCHITECTURE_PROPOSAL.md) | §3.1, §§5–8, §11, §16, §23: branch application, identity separation, Master authority, current reads/commands, stale/offline displays |
| [Quality plan](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md) | §§2–5, §§7/9–12: real storage/RPC/application layers, platform/network variants, security/recovery/localization gates |
| [Protected read contract](../../contracts/LOCAL-READ-PUBLIC-BEHAVIOR-v1.1.md) | Current read authority, coherent revision, failure/cancellation disclosure, explicitly stale/offline views |
| [RPC identity contract](../../contracts/LOCAL-RPC-IDENTITY-v1.md) | Actual physical peer and original employee/session binding; no client hint as authority |
| [Session renewal contract](../../contracts/LOCAL-SESSION-RENEWAL-IDENTITY-v1.md) | Successor authentication identity does not rewrite a pending business original |

Routes remain the authentic route/warehouse/station prerequisites of the bounded
quoted-Add profile. A configured route or station does not prove actual installed
kitchen execution. Route-less quotation and enabling positive execution are not
specified as successful variants here.

## Observable state and notice meanings

The blocked-unpaid state is based on a **current protected Master own-check read**
bound to the exact order, owner, activity, recorded revision and work. A cached
client capability or a bare command error cannot replace that observation. No new
availability endpoint or concrete read DTO is assumed by this specification.
An authoritative diagnostic may be UNKNOWN, UNAVAILABLE or NO_UNSENT_WORK and
must bind the exact check identity, recorded revision and unsent-portion count.
Legacy absence of the diagnostic is UNKNOWN, never an accepting or unavailable
default. NO_UNSENT_WORK asserts that no portion currently awaits sending; it is
not a claim of installed kitchen capability or a reason to deny issued-only
collection or existing money/original recovery.
The same meanings must be available in shared client and same-device cashier
flows, in English and Arabic. They must be visible text and accessible semantics;
color, an icon, a raw machine code or a disabled button alone is insufficient.
No exact wording was prescribed by the owner. The following sentences are
reference copy for the required meanings, not a newly prescribed resource API:

| State | English reference meaning | Arabic reference meaning |
| --- | --- | --- |
| Permitted blocked unpaid draft | Unpaid draft — kitchen sending unavailable. You can save and add items. Sending or starting payment collection requires kitchen sending to be available. | مسودة غير مدفوعة — الإرسال إلى المطبخ غير متاح. يمكنك الحفظ وإضافة أصناف. يتطلب إرسال الطلب أو بدء التحصيل إتاحة الإرسال إلى المطبخ. |
| Confirmed kitchen-only refusal | This request did not send work or start collection. Kitchen sending is unavailable. Keep the original request and retry when sending becomes available. | لم يرسل هذا الطلب عملًا إلى المطبخ ولم يبدأ التحصيل. الإرسال إلى المطبخ غير متاح. احتفظ بالطلب الأصلي وأعد المحاولة عندما يتاح الإرسال. |
| Generic source refusal | The Master could not authorize this request with the current required source. This operation did not save new work. Refresh the current branch state before retrying the same request. | تعذّر على الجهاز الرئيسي اعتماد هذا الطلب بالمصدر الحالي المطلوب. لم تحفظ هذه العملية عملًا جديدًا. حدّث حالة الفرع الحالية قبل إعادة محاولة الطلب نفسه. |
| Unknown kitchen availability on a saved check | Kitchen sending availability is unknown. This check is unpaid. Refresh the current check before sending or starting collection. | حالة الإرسال إلى المطبخ غير معروفة. هذا الطلب غير مدفوع. حدّث حالة الطلب الحالية قبل الإرسال أو بدء التحصيل. |
| No unsent work | No items awaiting kitchen send. | لا توجد أصناف بانتظار الإرسال إلى المطبخ. |
| Current permission refusal | This action is not permitted by the Master. Refresh your current access or sign in locally as required. | لا يسمح الجهاز الرئيسي بهذا الإجراء. حدّث صلاحياتك الحالية أو سجّل الدخول محليًا حسب الحاجة. |
| Unknown response | The result is not yet known. Check the original request; do not submit a second order, send or payment. | نتيجة الطلب غير معروفة بعد. تحقّق من الطلب الأصلي، ولا تنشئ طلبًا أو إرسالًا أو دفعة ثانية. |
| Local unsynchronized intent | Waiting for the Master. This draft has not been confirmed as saved at the branch. | بانتظار الجهاز الرئيسي. لم يُؤكَّد حفظ هذه المسودة في الفرع. |

The kitchen-only text applies to the bounded unpaid/unsent work. It must not
describe all already-issued obligations as uncollectible, hide recorded payments,
or imply that old stock or money was rolled back. Generic source unavailability
does not establish that kitchen sending is the only missing prerequisite.
Resource, plural and placeholder parity is required. Runtime language changes
preserve selection, amounts, saved form version and pending original identity.

Draft/Add controls remain reachable for a currently authorized owner when only
execution support is absent. A blocked explanation must not remove every FOOD
form or demand an unrelated activation grant. Send/initial collection controls
must prevent an ordinary successful path while unavailable; direct requests and
stale enabled controls remain subject to Master refusal. A public contract does
not require one particular disabled-button layout or a new availability endpoint.

## Fixture and assertion conventions

[fixtures.json](fixtures.json) is a requirements-level synthetic manifest, not a
production import format. Public guarded-Add payload examples follow their
documented canonical field representation; response variations otherwise name
semantic public fields without inventing an undocumented result DTO.

Every case starts from its own reset cut. The base company enables RESTAURANT and
CAFE, has authentic quoted recipe routes, and has **no actual kitchen execution
support**. Monetary values are EGP minor-unit integer strings. Tax, discounts and
service/delivery charges are explicitly zero in these fixtures; no tax or fiscal
qualification is claimed. Each of two additions is one distinct preparation of
one serving. The reference payable is 200.00 for two burgers or 60.00 for two teas.
An older 80.00 burger plus two new 100.00 burgers is 280.00; an older 25.00 tea plus
two new 30.00 teas is 85.00.

`NO_NEW_PHYSICAL_EFFECTS` means zero deltas in ingredient reservation/issue/value,
kitchen tasks/jobs/print instructions, collection locks, payment attempts or
physical instructions, tenders, actual cash, refunds and sale/revenue postings.
Saving permitted order/quote facts, their original result/audit and required
journal/synchronization work is allowed. Required denial/access audit is distinct
from a business effect. A nonrecording source refusal creates no committed
operation result, order/quote change or new physical effect.

Order revisions are compared with the exact independently read authoritative
record and its immutable original result. The public sources do not specify an
initial order revision or a universal one-step storage-revision formula. A
renderer-provided revision is not its own authoritative oracle.

## Layers, fixed variants and execution verdict

| Layer | Required boundary |
| --- | --- |
| C | Shared client/form/result/notice behavior with controlled public inputs; limited evidence only |
| P | Actual production Master and durable local SQLite path; fresh protected read or fresh storage connection independently observes committed state/result/effects |
| R | Actual admitted authenticated LAN RPC, captured current identity and Master transaction; no test-only checkout or in-memory substitute |
| W | Normal cashier application journey against those production services |
| D | Named installed platform/device, native lifecycle and accessibility observations |

Each case states its layers. `P+R+W` is required for the workflow family; C-only
success does not complete it. All local fixture provisioning must be synthetic.
No real transaction, external provider, central implementation or deployment is
needed or authorized. Central deferrals are never passes.

Network codes follow the original quality plan: N1 WAN/central absent with healthy
LAN/Master; N2 also no standby; N3 client/Master partition; N4 duplicate, reordered
or lost request/reply; N5 process/storage failure; N7 activated source/permission
changes. Healthy local baseline uses N1. Required roles are Windows, macOS,
Android, iPhone and iPad as Master and admitted client, plus the protected
same-device adapter. Native/physical results remain NOT RUN or BLOCKED if not
actually available; JVM or simulator results do not qualify every platform.

[cases.md](cases.md) defines 24 stable cases and finite named subvariants.
FBU-23 defines the fixed production workflow family. Freeze/version these files
before harness execution. Preserve cases, fixtures, assertions and expectations
unchanged while wiring the harness. A contract correction needs a separately
versioned rationale and retains the earlier result. Record tested revision,
fixture/reset cut, adapter/platform/network, observed outcome, required evidence
and any blocker for each executed variant.

## Unresolved contract details

1. The public contracts do not prescribe the concrete trusted blocked-state
   representation in a current protected Master check read or a client-visible
   cause binding for `CURRENT_SOURCE_UNAVAILABLE`. The behavioral diagnostic
   meanings and exact check/revision/count binding are required; concrete wire
   fields remain to be bound. That code can
   mean missing activity evidence or missing kitchen execution. A kitchen-only
   notice needs trusted cause information; otherwise use honest generic/unknown
   presentation. Recipe/station/client flags cannot fill this gap.
2. Literal EN/AR wording, notice placement and a specific retry/refresh interaction
   are not prescribed. Freeze the semantic requirements above; a chosen production
   presentation must preserve them and pass localization/accessibility checks.
3. Activity/channel disable, replacement and draining behavior for entire existing
   unpaid checks is undecided. These cases test admission of fresh protected
   actions only and do not infer cancellation, refund, reassignment or stock release.
4. Nonmonetary original-result disclosure after read permission revocation is
   undecided. Refuse fresh work and preserve the original; do not assert that a
   revoked caller can retrieve it. Positive recovery cases retain current permitted
   recovery/read authority.
5. A terminal recorded rejection has no follow-up. Exact acknowledgement/archive
   UI for a conclusively refused unpaid intent is not specified. Rendering or
   current unavailability cannot silently delete an unresolved original or rekey it.
6. Route-less quotes and positive installed kitchen ownership/lifetime evidence
   require separate work. Missing producer/harness/platform support is BLOCKED or
   NOT RUN, not permission to replace a required production path with a stand-in.

The mappings provide **partial additive coverage** of the listed original IDs.
They do not pass full kitchen delivery, cancellation, payment, recovery, all-device
or owner-acceptance scenarios. Development verification and owner acceptance
remain separate.
