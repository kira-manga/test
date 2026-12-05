package com.ukkera.pos.database

/**
 * Ordinary linked RETAIL Return financial witness profile. NONE is the only production behavior.
 * COMMIT_WITNESS_HELD is a held candidate: each CASE Accept on a linked normalized sale also writes
 * the exact immutable accepted-case part of the complete entitlement walk it already ran. Every
 * reader, eligibility, permission, refresh, recovery and capacity rule still uses the full walk;
 * nothing reads the witness yet. It never grants authority and is not RPC-selectable.
 */
public enum class RetailReturnEntitlementWitnessProfile { NONE, COMMIT_WITNESS_HELD }

/**
 * Separate held reader switch. FULL_WALK is the only production behavior. WITNESS_REPLAY_HELD lets
 * a CASE writer's linked entitlement source replay hash-linked deltas rooted at the latest Accept,
 * re-checking every current row/claim and each distinct owner's live WORK index; a rooted Accept
 * that wrote no delta falls back to the exact full walk. Native history keeps the full walk.
 * Corruption of immutable earlier producer content is then detected by history/audit rather than
 * on every Return, so this remains held. Not RPC-selectable and never grants authority.
 */
public enum class RetailReturnEntitlementReplayProfile { FULL_WALK, WITNESS_REPLAY_HELD }
