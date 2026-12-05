# Public FOOD selection preview contract

This appendix supplies public API and wire bindings for FOOD advisory selection
preview. It contains no implementation algorithms, test cases or expected amounts.

## Advisory source API

```kotlin
public interface TransactionFoodRecipeSourceV1 {
    public suspend fun prepareSelectionPreview(
        view: CommandReadView,
        activity: LocalSalesActivity,
        service: LocalFoodServiceV1,
        catalogRevision: Revision,
        portions: List<LocalFoodPortionSelectionV1>,
    ): PreparedFoodSelectionPreviewV1?
    // Existing unrelated members are omitted from this declaration excerpt.
}

public interface PreparedFoodSelectionPreviewV1 {
    public val scope: BranchScope
    public fun quote(snapshotId: DomainId, observedAt: UtcInstant): PricingSnapshot
}
```

Preparation captures immutable pricing facts. The public prepared preview exposes
scope and pricing only; it exposes no routable recipe snapshot. The existing saved
recipe preparation and saved quote APIs retain their separate contracts.

## Existing Create/Add selection requests

`LocalFoodRequestV1` is the public serializable request family. The preview codec
accepts only the following two request types.

```kotlin
@SerialName("CREATE")
data class Create(
    val orderId: DomainId,
    val activity: LocalSalesActivity,
    val service: LocalFoodServiceV1,
    val expectedCatalogRevision: Revision,
    val portions: List<LocalFoodPortionSelectionV1>,
) : LocalFoodRequestV1

@SerialName("ADD")
data class Add(
    val orderId: DomainId,
    val expectedOrderRevision: Revision,
    val expectedCatalogRevision: Revision,
    val portions: List<LocalFoodPortionSelectionV1>,
) : LocalFoodRequestV1

data class LocalFoodServiceV1(
    val channel: LocalSalesChannel,
    val reference: String,
    val seatNote: String = "",
)

data class LocalFoodPortionSelectionV1(
    val portionId: DomainId,
    val itemId: DomainId,
    val recipeId: DomainId,
    val expectedRecipeRevision: Revision,
    val choiceId: DomainId,
    val modifierIds: List<DomainId>,
    val quantity: Quantity,
    val itemNote: String = "",
    @EncodeDefault(EncodeDefault.Mode.NEVER) val lineId: DomainId? = null,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val seatNote: String = "",
) {
    val commercialLineId: DomainId get() = lineId ?: portionId
}
```

`LocalSalesActivity` declares `RESTAURANT`, `CAFE`, `CLOTHING`, `SUPERMARKET`;
FOOD Create encoding accepts `RESTAURANT` and `CAFE`. `LocalSalesChannel` declares
`COUNTER`, `DINE_IN`, `TAKEAWAY`, `DELIVERY`. The existing Create constructor refuses
`DELIVERY`; that channel uses its separately contracted draft path. A service label
does not itself declare branch service support.

Each portion ID is one configured serving. An explicit commercial line ID is
anchored by a member of the same new batch. The line seat note is separate from
`service.seatNote`. The public selection constructor requires positive quantity,
at most 16 distinct modifier IDs, item-note length at most 240 and seat-note length
at most 160. These text fields reject control characters. The existing command
profile permits at most 8 portions per command; selection encoding is bounded to
16,384 bytes. SKU/UOM precision and supported amount bounds remain separate inputs.

## Public selection codec and request digest

```kotlin
LocalFoodSelectionPreviewCodecV1.QUERY == ReadKey("sales.food.selection-preview", 1)

LocalFoodSelectionPreviewCodecV1.encode(request: LocalFoodRequestV1): StoredBytes
LocalFoodSelectionPreviewCodecV1.read(request: LocalFoodRequestV1): ReadRequest
LocalFoodSelectionPreviewCodecV1.result(bytes: StoredBytes): LocalFoodSelectionPreviewResultV1

LocalFoodCodecV1.encode(request: LocalFoodRequestV1): StoredBytes
LocalFoodCodecV1.decode(bytes: StoredBytes): LocalFoodRequestV1
LocalFoodCodecV1.normalize(bytes: StoredBytes): StoredBytes
```

For a valid Create/Add request, preview encoding is exactly its existing
`LocalFoodCodecV1.encode(request)` bytes. The public read request contains the
preview query key and those bytes. Canonical selection normalization is decode,
then encode using that existing typed codec.

The `Available.requestDigest` profile is SHA-256 of the canonical selection payload
bytes. It can be bound as `sha256(LocalFoodSelectionPreviewCodecV1.encode(request)
.copyBytes())` for an already typed valid request. Raw JSON whitespace is not the
digest input. Typed portion and modifier lists retain their supplied order in the
canonical payload; no list-order equivalence is declared here. Defaults are encoded
under the existing codec except the two `EncodeDefault.Mode.NEVER` fields above.
The wire is strict UTF-8 JSON with explicit nulls, no unknown-key acceptance, no
lenient parsing and no value coercion.

The public server query digest is a different profile:

```kotlin
queryDigest(
    scope: BranchScope,
    actorId: DomainId,
    key: ReadKey,
    normalized: StoredBytes,
): PayloadDigest
```

It binds the query-v1 profile, effective scope, actor, query name/version and
normalized payload. `ReadContext.semanticDigest` is the server query identity.
Neither digest is a business operation ID or reusable authority proof.

## Public read and result signatures

```kotlin
data class ReadKey(val name: String, val version: Int)
class ReadRequest(val query: ReadKey, val payload: StoredBytes)

class ReadContext internal constructor(
    val scope: BranchScope,
    val actorId: DomainId,
    val key: ReadKey,
    val semanticDigest: PayloadDigest,
)

sealed interface ReadReply {
    class Data internal constructor(
        val payload: StoredBytes,
        val branchRevision: Revision,
        val observedAt: UtcInstant,
    ) : ReadReply
    class Unavailable(val reason: ReadFailure) : ReadReply
}

sealed interface LocalFoodSelectionPreviewResultV1 {
    class Available(
        val requestDigest: PayloadDigest,
        val quote: PricingSnapshot,
    ) : LocalFoodSelectionPreviewResultV1
    class Unavailable(
        val reason: LocalFoodSelectionPreviewUnavailableV1,
    ) : LocalFoodSelectionPreviewResultV1
}

enum class LocalFoodSelectionPreviewUnavailableV1 {
    TARGET_UNAVAILABLE, SOURCE_UNAVAILABLE, CAPACITY_REQUIRED
}

enum class ReadFailure {
    AUTHORIZATION_DENIED, WRONG_SCOPE, UNKNOWN_QUERY, MALFORMED_REQUEST,
    WRITER_NOT_QUALIFIED, STORAGE_UNCERTAIN, SERVICE_BUSY
}
```

Actor, branch and permission claims are not request fields. A read failure contains
no partial projection. `ReadReply.Data` is published after the complete outer
storage read returns normally. Constructors with internal visibility are not
public evidence factories. A caller decodes a successful payload with the public
preview result codec; it does not construct a production success from these DTOs.
