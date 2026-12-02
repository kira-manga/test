package com.ukkera.pos.database

import com.ukkera.pos.catalog.store.LocalBranchCommerceRegistry
import com.ukkera.pos.catalog.store.NativeCompanyPublicationSignatureVerifier
import com.ukkera.pos.sales.store.UnavailableSalesPhysicalRecordingCapacityV2
import com.ukkera.pos.sales.store.UnavailableSalesRecordingCapacity
import com.ukkera.pos.sales.store.UnavailableSalesReturnPolicy
import com.ukkera.pos.security.DesktopSelfOwnedInstallationOwner
import com.ukkera.pos.security.LocalCompanyAuthorityResult
import com.ukkera.pos.security.LocalCompanyBusinessPublications
import com.ukkera.pos.security.SelfOwnedInstallationFailureV1
import com.ukkera.pos.security.SelfOwnedNativeOpenResult
import com.ukkera.pos.security.SelfOwnedNativeProfileV1
import com.ukkera.pos.security.readOriginalBusinessPublications
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.COPY_ATTRIBUTES
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Assume.assumeTrue

/** Self-authored supporting observation of actual POSIX file identity on a synthetic original. */
class OriginalDatabaseObjectIdentitySupportingTest {
    @Test fun sameBytesAndPathOnAnotherObjectCannotBecomeTheOriginalDatabase() = runBlocking {
        assumeTrue(System.getProperty("os.name") == "Linux")
        withTimeout(120_000L) {
            val fixture = DeviceReadmissionNativeEffectsSupportingTest.Fixture("database-object")
            try {
                fixture.install()
                assertEquals(LocalMasterLifecycleMode.OPERATIONAL, fixture.master.service.mode.value)
                fixture.master.close()
                val nativeRoot = fixture.root.resolve("master")
                val originalPath = nativeRoot.resolve("native-data/ukkera-self-owned-target-v1/database/master.db")
                val originalBytes = Files.readAllBytes(originalPath)
                val preserved = fixture.root.resolve("preserved-original.db")
                Files.move(originalPath, preserved, ATOMIC_MOVE)
                Files.copy(preserved, originalPath, COPY_ATTRIBUTES)
                assertFalse(Files.isSameFile(originalPath, preserved))
                assertContentEquals(originalBytes, Files.readAllBytes(originalPath))

                when (val native = DesktopSelfOwnedInstallationOwner.open(LanLinuxOriginalOs(nativeRoot), SelfOwnedNativeProfileV1.LIVE)) {
                    is SelfOwnedNativeOpenResult.Unresolved ->
                        assertEquals(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN, native.reason)
                    is SelfOwnedNativeOpenResult.Opened -> try {
                        val publications = assertIs<LocalCompanyAuthorityResult.Value<LocalCompanyBusinessPublications>>(
                            native.context.readOriginalBusinessPublications()).value
                        val registry = LocalBranchCommerceRegistry(NativeCompanyPublicationSignatureVerifier(publications.trust),
                            UnavailableSalesReturnPolicy, UnavailableSalesRecordingCapacity, UnavailableSalesPhysicalRecordingCapacityV2,
                            nativePublications = publications)
                        when (val startup = fixture.master.factory.fromOriginalContext(native.context, registry.commands, registry.reads,
                            UnavailablePhysicalRecordingExecutionGate, registry.nativeOriginalImports, registry.stockProjection,
                            registry.historyProducer)) {
                            is AndroidSelfOwnedMasterOpenResult.Unresolved ->
                                assertEquals(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN, startup.reason)
                            is AndroidSelfOwnedMasterOpenResult.Opened -> try {
                                assertEquals(LocalMasterLifecycleMode.UNRESOLVED, startup.service.mode.value)
                                assertNull(startup.service.client)
                            } finally { withContext(NonCancellable) { assertTrue(startup.service.quiesceAndClose()) } }
                        }
                    } finally { withContext(NonCancellable) { native.context.close() } }
                }
                assertContentEquals(originalBytes, Files.readAllBytes(preserved))
                assertContentEquals(originalBytes, Files.readAllBytes(originalPath))
                assertFalse(Files.isSameFile(originalPath, preserved))
            } finally { withContext(NonCancellable) { fixture.close() } }
        }
    }
}
