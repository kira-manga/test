# Approved return-window calculation — 2 November 2026

The owner approved the following local return-qualification rules:

1. Configured return windows use actual elapsed 24-hour periods, not civil-calendar
   days. A configured 14-day window expires exactly 336 hours after its approved
   starting timestamp.
2. The exact expiry timestamp is inclusive: a return submitted at or before expiry
   is within the window. Store closing time and operational business-day cutoff
   do not replace this timestamp.
3. Use authoritative timestamps, consistent timezone handling and an auditable
   record of return submission. A timely submission must not become late merely
   because staff qualify or process it later. Customer-entered dates alone do not
   establish authoritative submission or delivery evidence.
4. Do not infer additional defective-product or partial-delivery policy rules.
   Cases depending on those unresolved rules remain pending until applicable
   policies are approved.
5. Return duration and applicable policy are configurable. Continue original-source
   tracking, delivery history, timestamps and independent local implementation.

These decisions approve the timing convention, not every claim's legal eligibility,
category, delivery allocation, inspection, refund authority or applicable policy.
Preserve more favorable original promises and applicable rights, exact original
sale/portion and remaining entitlement, current Master authorization, immutable
submission history and all previous compatibility requirements.

Required tests include before/exactly-at/after expiry, configurable durations,
subsecond boundaries, later processing of timely submissions, consistent UTC/DST
behavior, missing/untrusted timestamps and unresolved defective/partial-delivery
cases. Arithmetic overflow must not silently extend a deadline or grant eligibility.
Unit timing tests do not substitute for genuine source/history integration tests.

Tracking: #53 under #27; unresolved applicable policy facts remain in #60.
