# Native-history admission for food refusals

An original streamed FOOD proposal cannot retain a terminal rejection unless its
exact rejection has an explicitly supported native-history qualification path.
A finite refusal code or Client declaration does not supply that qualification.
Missing support is a nonrecording hold, not an accepting default.

After discarding the transient proposal, unsupported FOOD refusals return
`CURRENT_SOURCE_UNAVAILABLE`. An unsupported `precondition.expired` refusal
returns `PRECONDITION_EXPIRED`. Neither path appends an operation, journal,
business mutation, audit, outbox or native history event. It does not invalidate
physical evidence or forget the Client's original request. No fresh operation,
reprice, source substitution or success response is authorized by this hold.

An explicitly qualified closed refusal continues through the existing protected
recording path, including all current authorization, resources, native ownership
and atomic persistence requirements. Qualification is not granted merely by
selecting an RPC profile. Existing RETURN qualification and unrelated command
admission behavior remain unchanged.

This requirement prevents creation of newly unqualified history; it is not a
repair or reinterpretation of an already retained original. Existing unsupported
history remains held. Full FOOD terminal-rejection recovery still requires a
genuine original captured-authorization/BEFORE-source producer and current
retained-disclosure integration, with real non-device and native verification.

Bounded admission checks can establish only rejection classification and
fail-closed selection. They do not qualify native proof, transaction atomicity,
restart or an installed workflow. Track implementation in POS #51/#59 and
deferred device execution in #63.
