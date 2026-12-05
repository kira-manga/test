# Current unpaid FOOD amount including ordinary prepared work

Version 3 integration contract for #28/#6 and #59. This is a required extension,
not an implementation or verification claim. It preserves the separate
[version 2 contract](LOCAL-FOOD-CURRENT-PAYABLE.md) and all older wire behavior.

## Business boundary

The original operational specification §§3, 5, 6 and 9 separates preparation,
fulfillment and money. Sending, preparing, readying or ordinarily serving dine-in
food does not erase its unpaid obligation or make it paid. An open check with no
collection can therefore have a known current unpaid amount across ordinary
NotSent, Queued, Preparing and Ready quantities, including Ready/Served quantities.
Current payable equals outstanding only within this uncollected boundary.

Preserve each saved batch's original item-net/tax postings and exact rounding.
Later catalog changes do not reprice saved work. Genuinely never-sent unpaid
cancellations remain excluded from the current amount, without deleting their
historical quote or quantity identity. An eligible empty check has known zero.

This extension does not resolve sent cancellations, waste, cancellation requests,
remakes, compensation or uncertain charge decisions. Those cases have no known
amount in this read. Collection-locked, paid, partly paid, unknown-money, closed
and picked-up work also have no known amount here; their actual financial and
fulfillment records remain authoritative. Null is unavailable/not applicable,
never a waiver, zero, a refund or permission to collect.

The bounded item-posting profile remains unchanged: unrelated charges, discounts
or unsupported postings need their own explicit obligation policy, not inferred
allocation. For an otherwise valid, authorized read with complete genuine sources,
an unsupported monetary interpretation leaves `currentUnpaidPayable:null`; it does
not by itself refuse the other valid read observations. This does not permit an
unsupported or malformed stored record to pass its required source validation.
Reads never issue/reserve/restore stock, start tasks, collect/refund
money or create a collection in order to display a total.

## Compatible protected read

`LocalFoodCheckKitchenCodecV3` uses `sales.food.check-kitchen.read`, version 3,
with the existing bounded `LocalFoodQueryV1.Order` selector. Its result has the
same field names as version 2: `food`, optional `kitchen`, optional `delivery`
and mandatory nullable `currentUnpaidPayable`. Version 1, version 2 and legacy
reads retain their existing validation, wire shapes and observations. In
particular, version 2 still has no current amount for sent quantities.
The existing selector page bound is 1–8 portions; the current order profile is
bounded to 32 portions. Saved price batches contain 1–8 portions, with at most
32 batches in this profile. Empty orders have no saved batch. These unchanged
profile bounds must not be widened or treated as permission for partial totals.

The amount and accompanying order, revision, portions, kitchen and delivery
observations must come from one actual current Master read. A known amount
requires the complete order's original price/portion/source history and current
stock relationships, including quantities outside the displayed page. Missing,
corrupt or mismatched required history refuses the read; it cannot yield a page
subtotal, a historical quote labeled current, a guessed zero or an accepting null.
Current employee/session/device/owner permission is mandatory before disclosure.
The existing request bounds and security rules are not relaxed.

Production registration and the restricted FOOD_CHECKS RPC profile must advertise
version 3 explicitly. The shared application prefers the highest installed
supported version before issuing its one request: 3, then 2, then 1 or legacy.
Failure, denial, malformed output or unavailable required source from the chosen
advertised version must not trigger a lower-version retry. A version-3 null amount
must not be replaced by a version-2 or historical amount.

## Shared presentation and verification

The shared application presents the verified current amount separately from the
explicitly historical original quoted total, in both supported languages. Legacy
presentation validation remains available for version-2 responses. Prepared-work
presentation is used only for an explicitly selected version-3 response; a UI hint
is neither Master authorization nor evidence of payment or native source custody.

Freeze independent requirements-derived cases before execution. Cover ordinary
mixed preparation and service, exact item-tax rounding, genuine never-sent
cancellation, complete/off-page membership, unchanged older versions, unavailable
states, current authorization, source failures and no fallback. Supporting pure
or controlled tests are not genuine Master/persistence/admitted-RPC/restart
qualification. Native device runs and owner acceptance remain separate campaigns.
Central implementation and verification remain held.
