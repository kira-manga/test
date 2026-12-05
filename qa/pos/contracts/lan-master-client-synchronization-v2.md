# LAN typed-view synchronization — supplemental public behavior v2

This additive contract supplements [v1](lan-master-client-synchronization-v1.md).
It preserves that contract, its frozen test design and every earlier outcome.
Current authorization, native ownership, original operation identity and recovery
requirements remain unchanged. It grants no offline authority.

## Changes without a business commit

An authorized projection can change when a time-dependent business rule becomes
effective or expires, even when the committed branch sequence does not change.
Every pull freshly authorizes and projects the selected view. `Unchanged` requires
both the same committed cut and the same exact projected payload. Otherwise the
response is a fresh authorized projection, including when only time changed it.
The cursor binds the projected payload digest as inert progress data, not a grant.
The Client adopts that replacement durably before publishing it.

A v1 expected-cut continuation establishes a common committed branch cut and
current authorization binding. Separate requests have their actual observation
times; that continuation alone does not establish one common time observation for
multiple selectors. This distinction does not waive coherent visible-query
requirements. The batch operation below provides that stronger observation.

## One coherent bounded snapshot batch

`pos.changes.snapshot-batch` v1 is an additive, closed `LAN_BUSINESS` route. It
accepts an ordered list of typed read selections and returns either the complete
ordered list of their authorized snapshots or one bounded refusal. It never
returns a partially successful batch.

All selections in a successful batch use one consistent Master business cut,
one observation time and the same current actor/device/session/admission/policy
binding. Every selection independently satisfies its installed query-specific
access rules. All replies retain their own exact selector and projection digest.
A batch is a fresh read; it never executes or retries a business mutation.
Neither caller-supplied cursor data nor a successful neighboring query can grant
another selection's access. Current authority is checked again at protected
delivery, as for individual snapshots.

The finite bounds are:

- 1 through 32 distinct normalized selections, in request order;
- at most 65,536 bytes per request payload and per projected payload;
- at most 65,536 aggregate raw request payload bytes;
- at most 65,536 aggregate raw projected payload bytes;
- at most 1,024 aggregate query authorization requirements;
- at most 524,288 bytes in each encoded RPC request/response, with the existing
  64-byte application-error bound.

Invalid count, duplicate normalized selection or oversized/malformed input is
`MALFORMED_REQUEST`. Excessive aggregate projected output or authorization
requirements is `CAPACITY_EXCEEDED`. There is no truncation, guessed empty data,
partial cursor advance or automatic mutation retry. Existing stricter per-query
limits and refusals still apply. A refused batch publishes no private partial
result and adopts no partial Client progress.

## Client presentation

A visible UI query may depend on several typed selections. The Client discovers
the required selections without presenting an incomplete result, obtains their
coherent batch, maps the view from that batch, and durably adopts the entire
projection/cursor batch atomically before publishing it. If the selected data
reveals another dependency, the Client reacquires a complete bounded batch before
presentation. It cannot label mixed earlier/later observations coherent.

Polling still freshly authorizes exact selections and replaces the whole affected
visible query when needed. Forms and unresolved physical originals remain owned
through updates. Late replies from a retired lifetime cannot repopulate a view.

This batch route does not widen restricted profiles or construct a display
audience. A restricted view with exactly one selection may retain individual
snapshot/pull semantics. A restricted multi-selection flow requires its own
genuine coherent operation; independent single responses are insufficient proof
of a common observation time.

No new latency SLA or cache authority is supplied. Execution and native/owner
acceptance remain separately reported.
