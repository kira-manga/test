# Serial source cancellation

This supplementary local contract clarifies coroutine lifecycle behavior; it does
not replace the frozen local serial-registration requirements or authorize native
source substitutes.

When a suspending source read is cancelled during serial activation preparation,
propagate that cancellation unchanged. Do not convert it into normally completed
preparation, source-unavailable admission or a new business decision. Do not continue
reading other sources, evaluate the mutation, or mutate the supplied request.

This contract does not prescribe rollback of previously committed effects, erasure
of originals, or reissuing uncertain native operations. Those existing recovery
requirements remain unchanged.
