# Zero-access renewal identity contract correction

Version 2.0.0. **FROZEN / NOT_RUN.** This eight-case specification preserves [frozen v1](../local-session-zero-access-v1/FREEZE.json) and its original outcomes.

The newly allowed [renewal identity contract](../../contracts/LOCAL-SESSION-RENEWAL-IDENTITY-v1.md) defines returned `sessionId` as the issued authentication-session identity. Successful refresh rotates both tokens and that identity in one local transaction, preserving the original work deadline and authorized work-session lineage. The successor issued ID therefore differs from the predecessor. Its preexisting public quote received separate source-fidelity review; that is contract provenance, not a current implementation or test result.

This resolves the earlier O-PHYSICAL-SESSION-ID question for the public returned view on successful refresh. Literal SQLite/native key layout and actual authoritative/durable lineage observation remain binding gaps. A different ID, matching scope, a client hint or authenticated reply alone cannot establish original lineage or authorization.

C02 uses an independently fixed successor UUID, symbolic rotated-credential observations and unchanged cutoff. M01 requires actual predecessor/successor identity difference, both-token rotation, atomic durable effects, retained original cutoff, independent current Master/lineage evidence, and explicit local re-login after lost refresh replies. Lost or ambiguous refresh remains unresolved and permits no cloud login or automatic repeat. The lost-refresh contract does not authorize abandoning or replaying an uncertain credential-login attempt.

C01/C03/C04/C05/M02/A01 case objects and all original business fixtures, failure/logout inputs, pending operation/actor/request/historical-session/evidence records remain unchanged. Known authority, no independent/unrelated sessions, uncertainty, zero automatic business submission, durability, separate positive-recovery contract and central hold remain unchanged.

The controlled IDs/timestamps/credential labels are synthetic observation inputs; they provide no native credential, provisioning, storage, RPC or lineage proof. Genuine Master/persistence/token/deadline/fault/RPC/platform prerequisites remain **BLOCKED / NOT_RUN**. The [freeze manifest](FREEZE.json) fixes these expectations before execution; no passing integration result or readiness claim is supplied.
