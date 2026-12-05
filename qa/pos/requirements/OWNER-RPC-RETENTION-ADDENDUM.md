# Owner directive: independently versioned reply-retention tests

Date: 15 November 2026. Applies to #88 alongside the unchanged original frozen
requirements and tests.

The owner approves a separately versioned, independently designed retention test
subject to all of these conditions:

1. Do not modify, weaken, remove, skip or silently replace the original frozen
   test or its failure. Preserve both test results and report them independently.
2. Directly verify actual reply retention and lifecycle behavior rather than
   relying solely on a shared-memory diagnostic counter.
3. Cover retention while required, retransmission where applicable,
   acknowledgment, cleanup and relevant concurrency/reconnection edge cases.
4. Thoroughly investigate the original discrepancy. If temporary send buffers
   explain the shared counter change, provide clear evidence establishing that
   explanation. A passing new test alone does not prove the implementation correct.
5. Do not mark #88 resolved or the LAN system fully verified until the discrepancy
   is understood, documented and the relevant acceptance criteria are satisfied.

This approval adds independent verification; it grants no waiver of result
durability, original identities, current authorization, delivery/Receipt ordering
or the official-library integration requirement.
