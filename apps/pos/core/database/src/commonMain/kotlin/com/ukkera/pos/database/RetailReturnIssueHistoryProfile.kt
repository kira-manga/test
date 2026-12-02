package com.ukkera.pos.database

/**
 * Ordinary RETAIL Return issue-history validation profile. FULL_HISTORY is the only production
 * behavior. SETTLED_WRITER_CUT_HELD is a held candidate: it lets one ordinary Return, inside its
 * authenticated rooted preparation cut, select the exact latest writers and the genuine first paid
 * Collection instead of replaying every earlier restoration. It must not be selected until its
 * parity and negative qualification pass. It never grants authority and is not RPC-selectable.
 */
public enum class RetailReturnIssueHistoryProfile { FULL_HISTORY, SETTLED_WRITER_CUT_HELD }
