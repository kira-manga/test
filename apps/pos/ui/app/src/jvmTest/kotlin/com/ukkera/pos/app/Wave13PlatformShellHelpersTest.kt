package com.ukkera.pos.app

import com.ukkera.pos.app.files.mimeForPurchasingDocumentMedia
import com.ukkera.pos.app.files.purchasingDocumentMediaForExtension
import com.ukkera.pos.app.files.purchasingDocumentMediaForMime
import com.ukkera.pos.app.files.validStrictPurchasingDocumentFileName
import com.ukkera.pos.app.files.validatePurchasingDocumentSize
import com.ukkera.pos.app.files.validateReportRelativePath
import com.ukkera.pos.app.resources.Res
import com.ukkera.pos.app.resources.brand_ar
import com.ukkera.pos.app.resources.brand_en
import com.ukkera.pos.app.setup.LocalSetupLanEndpoint
import com.ukkera.pos.app.setup.LocalSetupLanRole
import com.ukkera.pos.app.setup.LocalSetupLanStatus
import com.ukkera.pos.app.setup.LocalSetupLanView
import com.ukkera.pos.app.setup.LocalSetupPairingDocumentKind
import com.ukkera.pos.app.setup.defaultAppLanguageForTag
import com.ukkera.pos.app.setup.defaultExportFileName
import com.ukkera.pos.app.setup.isHostingLocalMaster
import com.ukkera.pos.app.setup.toLanConnectionBannerState
import com.ukkera.pos.app.ui.AppLanguage
import com.ukkera.pos.app.ui.clearJvmPosStringCacheForTest
import com.ukkera.pos.app.ui.jvmPosStringCacheLoadCountForTest
import com.ukkera.pos.app.ui.posResolvedText
import com.ukkera.pos.security.PurchasingEvidenceMediaV1
import java.util.concurrent.Callable
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Wave 13 shared commonMain platform-shell helper and concurrency tests. */
class Wave13PlatformShellHelpersTest {

    @Test
    fun defaultAppLanguageForTagHandlesArabicAndFallbackTags() {
        assertEquals(AppLanguage.ARABIC, defaultAppLanguageForTag("ar"))
        assertEquals(AppLanguage.ARABIC, defaultAppLanguageForTag("ar-EG"))
        assertEquals(AppLanguage.ARABIC, defaultAppLanguageForTag("AR_SA"))
        assertEquals(AppLanguage.ENGLISH, defaultAppLanguageForTag("en-US"))
        assertEquals(AppLanguage.ENGLISH, defaultAppLanguageForTag("fr"))
        assertEquals(AppLanguage.ENGLISH, defaultAppLanguageForTag(""))
        assertEquals(AppLanguage.ENGLISH, defaultAppLanguageForTag(null))
    }

    @Test
    fun lanViewProjectsToClientConnectionBannerAndHostingState() {
        val endpoint = LocalSetupLanEndpoint("192.168.1.50", 47470)
        assertEquals(LocalLanConnectionBannerState(), null.toLanConnectionBannerState())
        assertEquals(
            LocalLanConnectionBannerState(),
            LocalSetupLanView(role = LocalSetupLanRole.HOST, status = LocalSetupLanStatus.LISTENING, endpoint = endpoint)
                .toLanConnectionBannerState(),
        )
        assertEquals(
            LocalLanConnectionBannerState(LocalLanConnectionBannerStatus.RECONNECTING, "192.168.1.50", 47470),
            LocalSetupLanView(role = LocalSetupLanRole.CLIENT, status = LocalSetupLanStatus.CONNECTING, endpoint = endpoint)
                .toLanConnectionBannerState(),
        )
        assertEquals(
            LocalLanConnectionBannerState(LocalLanConnectionBannerStatus.OFFLINE, "192.168.1.50", 47470),
            LocalSetupLanView(role = LocalSetupLanRole.CLIENT, status = LocalSetupLanStatus.UNAVAILABLE, endpoint = endpoint)
                .toLanConnectionBannerState(),
        )

        assertFalse(isHostingLocalMaster(false, false, null, null))
        assertTrue(isHostingLocalMaster(true, false, null, null))
        assertTrue(isHostingLocalMaster(false, true, null, null))
        assertTrue(isHostingLocalMaster(false, false, null, null, extraForegroundHosting = true))
        assertTrue(
            isHostingLocalMaster(
                false,
                false,
                LocalSetupLanView(role = LocalSetupLanRole.HOST, status = LocalSetupLanStatus.LISTENING),
                null,
            ),
        )
        assertFalse(
            isHostingLocalMaster(
                false,
                false,
                LocalSetupLanView(role = LocalSetupLanRole.HOST, status = LocalSetupLanStatus.NOT_ATTACHED),
                null,
            ),
        )
    }

    @Test
    fun purchasingDocumentCommonValidatesNamesSizesAndMediaMappings() {
        assertTrue(validStrictPurchasingDocumentFileName("invoice-2026.pdf"))
        assertTrue(validStrictPurchasingDocumentFileName("receipt_01.jpg"))
        assertFalse(validStrictPurchasingDocumentFileName("."))
        assertFalse(validStrictPurchasingDocumentFileName(".."))
        assertFalse(validStrictPurchasingDocumentFileName("../escape.pdf"))
        assertFalse(validStrictPurchasingDocumentFileName("sub/file.pdf"))
        assertFalse(validStrictPurchasingDocumentFileName("sub\\file.pdf"))

        assertEquals(LocalPurchasingDocumentFileProblem.EMPTY_FILE, validatePurchasingDocumentSize(0L))
        assertNull(validatePurchasingDocumentSize(1L))
        assertNull(validatePurchasingDocumentSize(MAX_LOCAL_PURCHASING_DOCUMENT_FILE_BYTES.toLong()))
        assertEquals(
            LocalPurchasingDocumentFileProblem.TOO_LARGE,
            validatePurchasingDocumentSize(MAX_LOCAL_PURCHASING_DOCUMENT_FILE_BYTES.toLong() + 1L),
        )

        for (media in PurchasingEvidenceMediaV1.entries) {
            assertEquals(media, purchasingDocumentMediaForMime(mimeForPurchasingDocumentMedia(media)))
        }
        assertNull(purchasingDocumentMediaForMime("text/plain"))
        assertEquals(PurchasingEvidenceMediaV1.JPEG, purchasingDocumentMediaForExtension("photo.JPG"))
        assertEquals(PurchasingEvidenceMediaV1.JPEG, purchasingDocumentMediaForExtension("photo.jpeg"))
        assertEquals(PurchasingEvidenceMediaV1.PNG, purchasingDocumentMediaForExtension("scan.png"))
        assertEquals(PurchasingEvidenceMediaV1.PDF, purchasingDocumentMediaForExtension("invoice.pdf"))
        assertNull(purchasingDocumentMediaForExtension("malware.exe"))
    }

    @Test
    fun reportRelativePathValidationRejectsTraversalAndBackslashes() {
        validateReportRelativePath("")
        validateReportRelativePath("published/report.csv")
        validateReportRelativePath("receipts/abc/00.json")
        assertFailsWith<IllegalStateException> { validateReportRelativePath("../escape") }
        assertFailsWith<IllegalStateException> { validateReportRelativePath("published/./a.csv") }
        assertFailsWith<IllegalStateException> { validateReportRelativePath("published//a.csv") }
        assertFailsWith<IllegalStateException> { validateReportRelativePath("published\\a.csv") }
    }

    @Test
    fun pairingDocumentDefaultNamesAreNonEmptyAndUnique() {
        val names = LocalSetupPairingDocumentKind.entries.map { it.defaultExportFileName() }
        assertEquals(names.size, names.toSet().size)
        assertTrue(names.all { it.startsWith("ukkera-") && it.endsWith(".bin") })
    }

    @Test
    fun posStringsCacheLoadCounterDoesNotDoubleCountConcurrentColdMisses() {
        clearJvmPosStringCacheForTest()
        val threads = 8
        val pool = Executors.newFixedThreadPool(threads)
        val ready = CountDownLatch(threads)
        val go = CountDownLatch(1)
        try {
            val futures = (0 until threads).map {
                pool.submit(
                    Callable {
                        ready.countDown()
                        assertTrue(go.await(5, TimeUnit.SECONDS))
                        posResolvedText(AppLanguage.ENGLISH, Res.string.brand_en, Res.string.brand_ar)
                    },
                )
            }
            assertTrue(ready.await(5, TimeUnit.SECONDS))
            go.countDown()
            val results = futures.map { it.get(15, TimeUnit.SECONDS) }
            assertEquals(1, results.toSet().size)
            assertEquals(1L, jvmPosStringCacheLoadCountForTest())
        } finally {
            pool.shutdownNow()
            clearJvmPosStringCacheForTest()
        }
    }
}
