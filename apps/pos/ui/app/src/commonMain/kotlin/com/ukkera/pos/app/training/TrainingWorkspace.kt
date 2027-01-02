package com.ukkera.pos.app.training

import com.ukkera.pos.app.SessionDisplayContext
import com.ukkera.pos.app.navigation.RouteRegistry
import com.ukkera.pos.app.navigation.SecurityRoot
import com.ukkera.pos.app.ui.AppLanguage
import com.ukkera.pos.app.ui.LocalizedText
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Money
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import com.ukkera.pos.app.resources.*
import com.ukkera.pos.app.ui.posBilingualText
import com.ukkera.pos.app.ui.posResolvedText

data class BilingualText(val en: String, val ar: String) : LocalizedText {
    override val english: String get() = en
    override val arabic: String get() = ar
}
enum class TrainingCategory { GROCERY, BAKERY, CAFE, KITCHEN, CLOTHING }

data class TrainingProduct(
    val id: DomainId,
    val barcode: String,
    val name: BilingualText,
    val detail: BilingualText,
    val category: TrainingCategory,
    val unitPrice: Money,
    val available: Int,
) {
    init {
        require(barcode.length in 1..48 && barcode.all { it in '0'..'9' })
        require(unitPrice.currency == Currency.EGP && unitPrice.minor in 0..100_000_000)
        require(available in 0..9999)
        require(name.en.length in 1..120 && name.ar.length in 1..120)
    }
}

data class TrainingLine(val product: TrainingProduct, val quantity: Int) {
    init { require(quantity in 1..99 && quantity <= product.available) }
    val total: Money get() = Money(Currency.EGP, product.unitPrice.minor * quantity)
}

data class TrainingBasket(val lines: List<TrainingLine> = emptyList()) {
    val count: Int get() = lines.sumOf { it.quantity }
    val total: Money get() = lines.fold(Money(Currency.EGP, 0)) { sum, line -> sum + line.total }
}

/**
 * Entirely synthetic, bounded, in-memory rehearsal. No auth, storage, network, printing, payment or
 * outbox dependency exists here. Totals are a zero-tax illustration, NOT an authoritative price
 * snapshot, reservation, receipt, collection or durable operation result.
 */
class TrainingWorkspace(private val onDraftChanged: (Boolean) -> Unit = {}) {
    val sandbox: TrainingSandboxEngine = TrainingSandboxEngine()
    private val mutableBasket = MutableStateFlow(TrainingBasket())
    val basket: StateFlow<TrainingBasket> = mutableBasket.asStateFlow()
    var closed: Boolean = false
        private set

    init {
        activeSessionWorkspace = this
    }

    fun search(query: String, category: TrainingCategory?): List<TrainingProduct> {
        if (closed) return emptyList()
        val bounded = normalizeSearch(query.take(80))
        return sandbox.state.value.products.filter { product ->
            (category == null || product.category == category) &&
                (bounded.isBlank() || normalizeSearch(product.name.en + " " + product.name.ar + " " + product.barcode).contains(bounded))
        }
    }

    fun add(productId: DomainId): Boolean {
        if (closed) return false
        val product = sandbox.state.value.products.firstOrNull { it.id == productId } ?: return false
        val current = mutableBasket.value
        val line = current.lines.firstOrNull { it.product.id == productId }
        val quantity = (line?.quantity ?: 0) + 1
        if (quantity > minOf(99, product.available)) return false
        mutableBasket.value = TrainingBasket(if (line == null) current.lines + TrainingLine(product, 1)
            else current.lines.map { if (it.product.id == productId) it.copy(quantity = quantity) else it })
        onDraftChanged(true)
        return true
    }

    fun restoreLines(lines: List<TrainingLine>) {
        if (closed) return
        val liveById = sandbox.state.value.products.associateBy { it.id }
        val restored = lines.mapNotNull { line ->
            val currentProduct = liveById[line.product.id] ?: line.product
            val clampedQty = line.quantity.coerceAtMost(minOf(99, currentProduct.available))
            if (clampedQty > 0) TrainingLine(currentProduct, clampedQty) else null
        }
        mutableBasket.value = TrainingBasket(restored)
        onDraftChanged(restored.isNotEmpty())
    }

    fun removeOne(productId: DomainId) {
        if (closed) return
        mutableBasket.value = TrainingBasket(mutableBasket.value.lines.mapNotNull {
            when { it.product.id != productId -> it; it.quantity == 1 -> null; else -> it.copy(quantity = it.quantity - 1) }
        })
        onDraftChanged(mutableBasket.value.lines.isNotEmpty())
    }

    fun clear() {
        if (closed) return
        mutableBasket.value = TrainingBasket()
        onDraftChanged(false)
    }

    fun resetDemoData() {
        if (closed) return
        clear()
        sandbox.resetDemoData(keepIntroDismissed = true)
    }

    fun close() {
        if (closed) return
        closed = true
        mutableBasket.value = TrainingBasket()
        onDraftChanged(false)
        if (activeSessionWorkspace === this) {
            activeSessionWorkspace = null
        }
    }

    companion object {
        private var activeSessionWorkspace: TrainingWorkspace? = null
        private val fallbackSandbox: TrainingSandboxEngine by lazy { TrainingSandboxEngine() }
        private var preferredDisplayLanguage: AppLanguage = AppLanguage.ENGLISH

        public fun setDisplayLanguage(language: AppLanguage) {
            preferredDisplayLanguage = language
        }

        public fun currentSandbox(): TrainingSandboxEngine =
            activeSessionWorkspace?.takeUnless { it.closed }?.sandbox ?: fallbackSandbox

        public fun currentWorkspace(): TrainingWorkspace? =
            activeSessionWorkspace?.takeUnless { it.closed }

        private fun id(number: Int) = DomainId("00000000-0000-4000-8000-${number.toString().padStart(12, '0')}")

        fun display(company: Boolean, language: AppLanguage = preferredDisplayLanguage): SessionDisplayContext = SessionDisplayContext(
            actorId = id(900),
            companyId = id(901),
            branchId = if (company) null else id(902),
            actorName = posResolvedText(
                language,
                Res.string.pos_w19_trns_actor_name_en,
                Res.string.pos_w19_trns_actor_name_ar,
            ),
            companyName = posResolvedText(
                language,
                Res.string.pos_w19_trns_company_name_en,
                Res.string.pos_w19_trns_company_name_ar,
            ),
            branchName = if (company) null else posResolvedText(
                language,
                Res.string.pos_w19_trns_branch_name_en,
                Res.string.pos_w19_trns_branch_name_ar,
            ),
            allowedAreas = RouteRegistry.areas(if (company) SecurityRoot.COMPANY_WORKSPACE else SecurityRoot.BRANCH_WORKSPACE).toSet(),
        )

        val products = listOf(
            TrainingProduct(id(1), "000000000001", posBilingualText(Res.string.pos_workflow_fresh_milk_en, Res.string.pos_workflow_fresh_milk_ar), posBilingualText(Res.string.pos_workflow_s_1_litre_chilled_en, Res.string.pos_workflow_s_1_litre_chilled_ar), TrainingCategory.GROCERY, Money(Currency.EGP, 4250), 24),
            TrainingProduct(id(2), "000000000002", posBilingualText(Res.string.pos_workflow_basmati_rice_en, Res.string.pos_workflow_basmati_rice_ar), posBilingualText(Res.string.pos_workflow_s_1_kg_sealed_pack_en, Res.string.pos_workflow_s_1_kg_sealed_pack_ar), TrainingCategory.GROCERY, Money(Currency.EGP, 7800), 18),
            TrainingProduct(id(3), "000000000003", posBilingualText(Res.string.pos_workflow_olive_oil_en, Res.string.pos_workflow_olive_oil_ar), posBilingualText(Res.string.pos_workflow_s_250_ml_extra_virgin_en, Res.string.pos_workflow_s_250_ml_extra_virgin_ar), TrainingCategory.GROCERY, Money(Currency.EGP, 14500), 8),
            TrainingProduct(id(4), "000000000004", posBilingualText(Res.string.pos_workflow_still_water_en, Res.string.pos_workflow_still_water_ar), posBilingualText(Res.string.pos_workflow_s_600_ml_bottle_en, Res.string.pos_workflow_s_600_ml_bottle_ar), TrainingCategory.GROCERY, Money(Currency.EGP, 1000), 48),
            TrainingProduct(id(5), "000000000005", posBilingualText(Res.string.pos_workflow_butter_croissant_en, Res.string.pos_workflow_butter_croissant_ar), posBilingualText(Res.string.pos_workflow_s_1_piece_bakery_en, Res.string.pos_workflow_s_1_piece_bakery_ar), TrainingCategory.BAKERY, Money(Currency.EGP, 3500), 12),
            TrainingProduct(id(6), "000000000006", posBilingualText(Res.string.pos_workflow_sourdough_loaf_en, Res.string.pos_workflow_sourdough_loaf_ar), posBilingualText(Res.string.pos_workflow_s_1_loaf_bakery_en, Res.string.pos_workflow_s_1_loaf_bakery_ar), TrainingCategory.BAKERY, Money(Currency.EGP, 6500), 6),
            TrainingProduct(id(7), "000000000007", posBilingualText(Res.string.pos_workflow_cappuccino_en, Res.string.pos_workflow_cappuccino_ar), posBilingualText(Res.string.pos_workflow_regular_whole_milk_en, Res.string.pos_workflow_regular_whole_milk_ar), TrainingCategory.CAFE, Money(Currency.EGP, 5500), 30),
            TrainingProduct(id(8), "000000000008", posBilingualText(Res.string.pos_workflow_mint_tea_en, Res.string.pos_workflow_mint_tea_ar), posBilingualText(Res.string.pos_workflow_regular_no_sugar_en, Res.string.pos_workflow_regular_no_sugar_ar), TrainingCategory.CAFE, Money(Currency.EGP, 3000), 30),
            TrainingProduct(id(9), "000000000009", posBilingualText(Res.string.pos_workflow_grilled_chicken_wrap_en, Res.string.pos_workflow_grilled_chicken_wrap_ar), posBilingualText(Res.string.pos_workflow_regular_no_additions_en, Res.string.pos_workflow_regular_no_additions_ar), TrainingCategory.KITCHEN, Money(Currency.EGP, 9500), 15),
            TrainingProduct(id(10), "000000000010", posBilingualText(Res.string.pos_workflow_garden_salad_en, Res.string.pos_workflow_garden_salad_ar), posBilingualText(Res.string.pos_workflow_regular_dressing_aside_en, Res.string.pos_workflow_regular_dressing_aside_ar), TrainingCategory.KITCHEN, Money(Currency.EGP, 6000), 10),
            TrainingProduct(id(11), "000000000011", posBilingualText(Res.string.pos_workflow_cotton_t_shirt_en, Res.string.pos_workflow_cotton_t_shirt_ar), posBilingualText(Res.string.pos_workflow_navy_medium_variant_en, Res.string.pos_workflow_navy_medium_variant_ar), TrainingCategory.CLOTHING, Money(Currency.EGP, 24900), 4),
            TrainingProduct(id(12), "000000000012", posBilingualText(Res.string.pos_workflow_linen_shirt_en, Res.string.pos_workflow_linen_shirt_ar), posBilingualText(Res.string.pos_workflow_sand_large_variant_en, Res.string.pos_workflow_sand_large_variant_ar), TrainingCategory.CLOTHING, Money(Currency.EGP, 49900), 3),
        )

        /** Normalizes Arabic/Persian digits without dropping barcode leading zeros. */
        fun normalizeSearch(value: String): String = value.trim().lowercase().map { character ->
            when (character) {
                in '٠'..'٩' -> '0' + (character - '٠')
                in '۰'..'۹' -> '0' + (character - '۰')
                else -> character
            }
        }.joinToString("")
    }
}
