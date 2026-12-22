package com.ukkera.pos.app.ui

import com.ukkera.pos.app.resources.*
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.util.Locale
import java.util.concurrent.Callable
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PosStringsCacheTest {
    private lateinit var originalLocale: Locale

    @Before
    fun setUp() {
        originalLocale = Locale.getDefault()
        clearJvmPosStringCacheForTest()
    }

    @After
    fun tearDown() {
        Locale.setDefault(originalLocale)
        clearJvmPosStringCacheForTest()
    }

    @Test
    fun formatPosResourceArgsMatchesPositionalSequentialPercentAndArabicTemplates() {
        assertEquals(
            "Scale label decoded: PLU 1042 · 1.250 kg",
            formatPosResourceArgs("Scale label decoded: PLU %1\$s · %2\$s kg", arrayOf("1042", "1.250")),
        )
        assertEquals(
            "Order #42 for Omar (42)",
            formatPosResourceArgs("Order #%1\$d for %2\$s (%1\$d)", arrayOf<Any>(42, "Omar")),
        )
        assertEquals(
            "Order #42 for Omar",
            formatPosResourceArgs("Order #%d for %s", arrayOf<Any>(42, "Omar")),
        )
        assertEquals(
            "Second=B, First=A",
            formatPosResourceArgs("Second=%2\$s, First=%1\$s", arrayOf("A", "B")),
        )
        assertEquals(
            "تمت قراءة ملصق الميزان: رمز الصنف ⁦1042⁩ · ⁦1.250 kg⁩",
            formatPosResourceArgs("تمت قراءة ملصق الميزان: رمز الصنف ⁦%1\$s⁩ · ⁦%2\$s kg⁩", arrayOf("1042", "1.250")),
        )
        assertEquals(
            "طلب رقم 7 للعميل سارة",
            formatPosResourceArgs("طلب رقم %d للعميل %s", arrayOf<Any>(7, "سارة")),
        )
        assertEquals(
            "Discount 15% (100% ready for Coffee)",
            formatPosResourceArgs("Discount 15% (100%% ready for %s)", arrayOf("Coffee")),
        )
        assertEquals(
            "Literal %1\$s and %5\$s",
            formatPosResourceArgs("Literal %%1\$s and %5\$s", arrayOf("onlyOne")),
        )
    }

    @Test
    fun cachedResolutionMatchesComposeGetStringForEnglishAndArabicAndHitsCache() {
        val expectedEnNoArgs = runBlocking { getString(Res.string.brand_en) }
        val expectedArNoArgs = runBlocking { getString(Res.string.brand_ar) }
        val expectedEnOneArg = runBlocking { getString(Res.string.available_en, "24") }
        val expectedArOneArg = runBlocking { getString(Res.string.available_ar, "24") }
        val expectedEnTwoArgs1 = runBlocking { getString(Res.string.pos_register_scale_label_decoded_plu_kg_en, "1001", "2.500") }
        val expectedEnTwoArgs2 = runBlocking { getString(Res.string.pos_register_scale_label_decoded_plu_kg_en, "2099", "0.750") }
        val expectedArTwoArgs1 = runBlocking { getString(Res.string.pos_register_scale_label_decoded_plu_kg_ar, "1001", "2.500") }
        val expectedArTwoArgs2 = runBlocking { getString(Res.string.pos_register_scale_label_decoded_plu_kg_ar, "2099", "0.750") }
        val expectedEnTraining = runBlocking { getString(Res.string.pos_platform_training_en, 1) }
        val expectedArTraining = runBlocking { getString(Res.string.pos_platform_training_ar, 1) }

        clearJvmPosStringCacheForTest()

        // Plain no-arg EN + AR resources load once each and then hit cache.
        assertEquals(expectedEnNoArgs, posResolvedText(AppLanguage.ENGLISH, Res.string.brand_en, Res.string.brand_ar))
        assertEquals(1L, jvmPosStringCacheLoadCountForTest())
        repeat(20) {
            assertEquals(expectedEnNoArgs, posResolvedText(AppLanguage.ENGLISH, Res.string.brand_en, Res.string.brand_ar))
        }
        assertEquals(1L, jvmPosStringCacheLoadCountForTest())

        assertEquals(expectedArNoArgs, posResolvedText(AppLanguage.ARABIC, Res.string.brand_en, Res.string.brand_ar))
        assertEquals(2L, jvmPosStringCacheLoadCountForTest())
        repeat(20) {
            assertEquals(expectedArNoArgs, posResolvedText(AppLanguage.ARABIC, Res.string.brand_en, Res.string.brand_ar))
        }
        assertEquals(2L, jvmPosStringCacheLoadCountForTest())

        // Single-arg EN + AR resources load template once and format in-memory.
        assertEquals(expectedEnOneArg, posResolvedText(AppLanguage.ENGLISH, Res.string.available_en, Res.string.available_ar, "24"))
        assertEquals(expectedArOneArg, posResolvedText(AppLanguage.ARABIC, Res.string.available_en, Res.string.available_ar, "24"))
        assertEquals(4L, jvmPosStringCacheLoadCountForTest())
        assertEquals(
            runBlocking { getString(Res.string.available_en, "99") },
            posResolvedText(AppLanguage.ENGLISH, Res.string.available_en, Res.string.available_ar, "99"),
        )
        assertEquals(
            runBlocking { getString(Res.string.available_ar, "99") },
            posResolvedText(AppLanguage.ARABIC, Res.string.available_en, Res.string.available_ar, "99"),
        )
        assertEquals(4L, jvmPosStringCacheLoadCountForTest())

        // Multi-arg (%1$s, %2$s) EN + AR resources load template once across varied argument calls.
        assertEquals(
            expectedEnTwoArgs1,
            posResolvedText(
                AppLanguage.ENGLISH,
                Res.string.pos_register_scale_label_decoded_plu_kg_en,
                Res.string.pos_register_scale_label_decoded_plu_kg_ar,
                "1001",
                "2.500",
            ),
        )
        assertEquals(5L, jvmPosStringCacheLoadCountForTest())
        repeat(25) {
            assertEquals(
                expectedEnTwoArgs2,
                posResolvedText(
                    AppLanguage.ENGLISH,
                    Res.string.pos_register_scale_label_decoded_plu_kg_en,
                    Res.string.pos_register_scale_label_decoded_plu_kg_ar,
                    "2099",
                    "0.750",
                ),
            )
        }
        assertEquals(5L, jvmPosStringCacheLoadCountForTest())

        assertEquals(
            expectedArTwoArgs1,
            posResolvedText(
                AppLanguage.ARABIC,
                Res.string.pos_register_scale_label_decoded_plu_kg_en,
                Res.string.pos_register_scale_label_decoded_plu_kg_ar,
                "1001",
                "2.500",
            ),
        )
        assertEquals(6L, jvmPosStringCacheLoadCountForTest())
        repeat(25) {
            assertEquals(
                expectedArTwoArgs2,
                posResolvedText(
                    AppLanguage.ARABIC,
                    Res.string.pos_register_scale_label_decoded_plu_kg_en,
                    Res.string.pos_register_scale_label_decoded_plu_kg_ar,
                    "2099",
                    "0.750",
                ),
            )
        }
        assertEquals(6L, jvmPosStringCacheLoadCountForTest())

        // Numeric arg parity (Int -> formatted string) matches Compose getString.
        assertEquals(
            expectedEnTraining,
            posResolvedText(AppLanguage.ENGLISH, Res.string.pos_platform_training_en, Res.string.pos_platform_training_ar, 1),
        )
        assertEquals(
            expectedArTraining,
            posResolvedText(AppLanguage.ARABIC, Res.string.pos_platform_training_en, Res.string.pos_platform_training_ar, 1),
        )
        assertEquals(8L, jvmPosStringCacheLoadCountForTest())
        assertEquals(
            runBlocking { getString(Res.string.pos_platform_training_en, 2) },
            posResolvedText(AppLanguage.ENGLISH, Res.string.pos_platform_training_en, Res.string.pos_platform_training_ar, 2),
        )
        assertEquals(8L, jvmPosStringCacheLoadCountForTest())
    }

    @Test
    fun cacheIsLocaleAwareAndThreadSafe() {
        Locale.setDefault(Locale.US)
        assertEquals(
            runBlocking { getString(Res.string.available_en, "5") },
            posResolvedText(AppLanguage.ENGLISH, Res.string.available_en, Res.string.available_ar, "5"),
        )
        assertEquals(1L, jvmPosStringCacheLoadCountForTest())

        // Switching JVM default locale uses a distinct cache namespace.
        Locale.setDefault(Locale.forLanguageTag("ar-EG"))
        assertEquals(
            runBlocking { getString(Res.string.available_en, "5") },
            posResolvedText(AppLanguage.ENGLISH, Res.string.available_en, Res.string.available_ar, "5"),
        )
        assertEquals(2L, jvmPosStringCacheLoadCountForTest())
        // Repeated call in ar-EG hits cache.
        assertEquals(
            runBlocking { getString(Res.string.available_en, "8") },
            posResolvedText(AppLanguage.ENGLISH, Res.string.available_en, Res.string.available_ar, "8"),
        )
        assertEquals(2L, jvmPosStringCacheLoadCountForTest())

        // Returning to en-US hits the previously cached entry with zero reload.
        Locale.setDefault(Locale.US)
        assertEquals(
            runBlocking { getString(Res.string.available_en, "11") },
            posResolvedText(AppLanguage.ENGLISH, Res.string.available_en, Res.string.available_ar, "11"),
        )
        assertEquals(2L, jvmPosStringCacheLoadCountForTest())

        // Concurrent readers across EN and AR formatted resources remain consistent.
        val expectedEn = runBlocking { getString(Res.string.pos_register_scale_label_decoded_plu_kg_en, "77", "1.500") }
        val expectedAr = runBlocking { getString(Res.string.pos_register_scale_label_decoded_plu_kg_ar, "77", "1.500") }
        val threads = 8
        val pool = Executors.newFixedThreadPool(threads)
        val startGate = CountDownLatch(1)
        try {
            val futures = (0 until threads).map { worker ->
                pool.submit(
                    Callable {
                        assertTrue(startGate.await(5, TimeUnit.SECONDS))
                        repeat(100) {
                            val actual = posResolvedText(
                                if (worker % 2 == 0) AppLanguage.ENGLISH else AppLanguage.ARABIC,
                                Res.string.pos_register_scale_label_decoded_plu_kg_en,
                                Res.string.pos_register_scale_label_decoded_plu_kg_ar,
                                "77",
                                "1.500",
                            )
                            assertEquals(if (worker % 2 == 0) expectedEn else expectedAr, actual)
                        }
                    },
                )
            }
            startGate.countDown()
            futures.forEach { it.get(15, TimeUnit.SECONDS) }
        } finally {
            pool.shutdownNow()
        }
    }
}
