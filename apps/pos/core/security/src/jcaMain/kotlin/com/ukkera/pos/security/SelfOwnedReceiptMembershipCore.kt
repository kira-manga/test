package com.ukkera.pos.security

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.atomic.AtomicBoolean
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.withContext

/** Platform-native file-system entry identity stamp for receipt-membership encrypted DATA. */
internal interface SelfOwnedReceiptMembershipStamp {
    val byteSize: Long
    fun sameIdentity(other: SelfOwnedReceiptMembershipStamp): Boolean
    fun sameDirectory(other: SelfOwnedReceiptMembershipStamp): Boolean
}

/** Platform-native open file or directory descriptor owned by receipt-membership DATA. */
internal interface SelfOwnedReceiptMembershipHandle {
    fun stamp(): SelfOwnedReceiptMembershipStamp
    fun preadAt(buffer: ByteArray, offset: Int, length: Int, position: Long): Int
    fun pwriteAt(bytes: ByteArray, offset: Int, length: Int, position: Long): Int
    fun closeActual()

    companion object {
        const val INTERRUPTED: Int = Int.MIN_VALUE
    }
}

/** Platform file-system custody port for [SelfOwnedReceiptMembershipCore] (Android POSIX vs Desktop). */
internal interface SelfOwnedReceiptMembershipPlatform {
    val baseDirectory: String
    fun child(directory: String, name: String): String
    fun observeOrNull(path: String): SelfOwnedReceiptMembershipStamp?
    fun requireParentDirectory(stamp: SelfOwnedReceiptMembershipStamp)
    fun requireOwnedDirectory(stamp: SelfOwnedReceiptMembershipStamp, parent: SelfOwnedReceiptMembershipStamp)
    fun requireOwnedFile(stamp: SelfOwnedReceiptMembershipStamp, directory: SelfOwnedReceiptMembershipStamp)
    fun createDirectory(path: String)
    fun openDirectory(
        path: String,
        expected: SelfOwnedReceiptMembershipStamp,
        register: (SelfOwnedReceiptMembershipHandle) -> Unit,
    ): SelfOwnedReceiptMembershipHandle
    fun createFile(
        path: String,
        register: (SelfOwnedReceiptMembershipHandle) -> Unit,
    ): SelfOwnedReceiptMembershipHandle
    fun afterFileCreated(handle: SelfOwnedReceiptMembershipHandle) {}
    fun openExistingFile(
        path: String,
        register: (SelfOwnedReceiptMembershipHandle) -> Unit,
    ): SelfOwnedReceiptMembershipHandle
    fun verifyOpenHandles(
        parent: SelfOwnedReceiptMembershipHandle,
        directory: SelfOwnedReceiptMembershipHandle,
        file: SelfOwnedReceiptMembershipHandle,
    ) {}
    fun listNames(directory: String, maxNames: Int, active: Boolean): List<String>
    fun remove(path: String)
}

/**
 * Independent immutable encrypted DATA, registered with the original installation lifetime
 * before any key/file acquisition. Only live keys, owned identities and counters survive a
 * park; no original reader, trusted root or offset collection is retained or recovered.
 */
internal open class SelfOwnedReceiptMembershipCore(
    private val platform: SelfOwnedReceiptMembershipPlatform,
    private val owner: AndroidSelfOwnedInstallationLifetime,
    private val work: AndroidOwnedInstallationWork,
    readIdentity: Any?,
) : SelfOwnedNativeReceiptMembershipDataController, SelfOwnedReceiptMembershipStore {
    @Volatile private var state = SelfOwnedReceiptMembershipState.NEW
    private val busy = AtomicBoolean(false)
    private val denied = AtomicBoolean(false)
    private var readIdentity: Any? = readIdentity
    private var directory: String? = null
    private var directoryCreated = false
    private var directoryRemoved = false
    private var fileCreated = false
    private var fileRemoved = false
    private var parentStamp: SelfOwnedReceiptMembershipStamp? = null
    private var directoryStamp: SelfOwnedReceiptMembershipStamp? = null
    private var fileStamp: SelfOwnedReceiptMembershipStamp? = null
    private var parentDescriptor: SelfOwnedReceiptMembershipHandle? = null
    private var directoryDescriptor: SelfOwnedReceiptMembershipHandle? = null
    private var fileDescriptor: SelfOwnedReceiptMembershipHandle? = null
    private val descriptors = mutableListOf<SelfOwnedReceiptMembershipHandle>()
    private var encryptionKey: SecretKey? = null
    private var locatorKey: SecretKey? = null
    private var resourceId: ByteArray? = null
    private var noncePrefix: ByteArray? = null
    private var constructionCompleted = false
    private var nextSequence = 1L
    private var endOffset = 0L

    override val stateNative: SelfOwnedReceiptMembershipState get() = state
    override val readIdentityNative: Any? get() = readIdentity

    override fun belongsToReadNative(identity: Any): Boolean = readIdentity === identity

    override fun requireActuallyParkedNative() {
        known(state == SelfOwnedReceiptMembershipState.PARKED && !busy.get() && descriptors.isEmpty() &&
            parentDescriptor == null && directoryDescriptor == null && fileDescriptor == null)
    }

    override fun requireCompletedBuildParkedNative() {
        requireActuallyParkedNative()
        known(constructionCompleted && !denied.get() && readIdentity != null &&
            directoryCreated && !directoryRemoved && fileCreated && !fileRemoved &&
            parentStamp != null && directoryStamp != null && fileStamp != null &&
            encryptionKey != null && locatorKey != null && resourceId != null && noncePrefix != null)
    }

    override fun requirePreparedForDeliveryNoIo() {
        known(state == SelfOwnedReceiptMembershipState.PREPARED && constructionCompleted && !busy.get() && !denied.get() && readIdentity != null &&
            parentDescriptor != null && directoryDescriptor != null && fileDescriptor != null)
    }

    override fun activatePreparedNoIo() {
        requirePreparedForDeliveryNoIo()
        readIdentity = null
        state = SelfOwnedReceiptMembershipState.ACTIVE
    }

    override fun abandonDeliveryNoIo() { denied.set(true); readIdentity = null }
    override fun denyUseNoIo() { denied.set(true) }

    override fun openNative() {
        known(state == SelfOwnedReceiptMembershipState.NEW)
        state = SelfOwnedReceiptMembershipState.OPENING
        owner.requireReceiptMembershipDataNative(this)
        val random = SecureRandom()
        resourceId = ByteArray(16)
        random.nextBytes(requireNotNull(resourceId))
        noncePrefix = ByteArray(4)
        random.nextBytes(requireNotNull(noncePrefix))
        encryptionKey = KeyGenerator.getInstance("AES").apply { init(256, random) }.generateKey()
        val keyBytes = ByteArray(32)
        try { random.nextBytes(keyBytes); locatorKey = SecretKeySpec(keyBytes, "HmacSHA256") }
        finally { keyBytes.fill(0) }

        val parent = platform.baseDirectory
        val observedParent = observe(parent)
        platform.requireParentDirectory(observedParent)
        parentStamp = observedParent
        parentDescriptor = platform.openDirectory(parent, observedParent) { descriptors += it }
        val name = DIRECTORY_PREFIX + requireNotNull(resourceId).joinToString("") {
            (it.toInt() and 255).toString(16).padStart(2, '0')
        }
        val ownedDirectory = platform.child(parent, name)
        directory = ownedDirectory
        known(platform.observeOrNull(ownedDirectory) == null)
        platform.createDirectory(ownedDirectory)
        directoryCreated = true
        val observedDirectory = observe(ownedDirectory)
        platform.requireOwnedDirectory(observedDirectory, observedParent)
        directoryStamp = observedDirectory
        directoryDescriptor = platform.openDirectory(ownedDirectory, observedDirectory) { descriptors += it }
        known(platform.listNames(ownedDirectory, 0, active = true).isEmpty())

        val file = platform.child(ownedDirectory, FILE_NAME)
        val createdFile = platform.createFile(file) { descriptors += it }
        fileDescriptor = createdFile
        fileCreated = true
        platform.afterFileCreated(createdFile)
        val observedFile = createdFile.stamp()
        platform.requireOwnedFile(observedFile, observedDirectory)
        known(observedFile.sameIdentity(observe(file)) && observedFile.byteSize == 0L)
        fileStamp = observedFile
        state = if (readIdentity == null) SelfOwnedReceiptMembershipState.ACTIVE else SelfOwnedReceiptMembershipState.BUILDING
        owner.requireReceiptMembershipDataNative(this)
        checkFootprint(open = true, active = true)
        constructionCompleted = true
    }

    override fun reopenAfterClosedReadNative() {
        requireCompletedBuildParkedNative()
        state = SelfOwnedReceiptMembershipState.REOPENING
        owner.requireReceiptMembershipDataNative(this)
        checkFootprint(open = false, active = true)
        parentDescriptor = platform.openDirectory(platform.baseDirectory, requireNotNull(parentStamp)) { descriptors += it }
        directoryDescriptor = platform.openDirectory(requireNotNull(directory), requireNotNull(directoryStamp)) { descriptors += it }
        // The file must be the exact existing DATA file; reopen has no CREATE or replacement edge.
        fileDescriptor = platform.openExistingFile(platform.child(requireNotNull(directory), FILE_NAME)) { descriptors += it }
        state = SelfOwnedReceiptMembershipState.PREPARED
        owner.requireReceiptMembershipDataNative(this)
        checkFootprint(open = true, active = true)
    }

    override suspend fun append(bytes: ByteArray): ByteArray {
        input(bytes.size in 1..MAX_BLOCK)
        return dataWork { token ->
            val copied = bytes.copyOf()
            task(token, clear = { copied.fill(0) }, dispose = { it.fill(0) }) { appendNative(copied, token) }
        }
    }

    override suspend fun appendBatch(blocks: List<ByteArray>): List<ByteArray> {
        input(blocks.size in 1..SelfOwnedNativeReceiptMembershipData.MAX_APPEND_BLOCKS &&
            blocks.all { it.size in 1..MAX_BLOCK } &&
            blocks.sumOf { it.size.toLong() } <= SelfOwnedNativeReceiptMembershipData.MAX_APPEND_BYTES)
        return dataWork { token ->
            val copied = ArrayList<ByteArray>(blocks.size)
            try { for (block in blocks) copied += block.copyOf() }
            catch (failure: Throwable) { copied.forEach { it.fill(0) }; throw failure }
            task(token, clear = { copied.forEach { it.fill(0) } },
                dispose = { ids -> ids.forEach { it.fill(0) } }) {
                val ids = ArrayList<ByteArray>(copied.size)
                try {
                    for (block in copied) {
                        work.requireActive()
                        ids += appendNative(block, token)
                    }
                    ids
                } catch (failure: Throwable) { ids.forEach { it.fill(0) }; throw failure }
            }
        }
    }

    override suspend fun read(blockId: ByteArray): ByteArray {
        input(blockId.size == ID_BYTES)
        return dataWork { token ->
            val copied = blockId.copyOf()
            task(token, clear = { copied.fill(0) }, dispose = { it.fill(0) }) { readNative(copied, token) }
        }
    }

    override suspend fun readPair(firstId: ByteArray, secondId: ByteArray): Pair<ByteArray, ByteArray> {
        input(firstId.size == ID_BYTES && secondId.size == ID_BYTES)
        return dataWork { token ->
            val first = firstId.copyOf()
            val second = secondId.copyOf()
            task(token, clear = { first.fill(0); second.fill(0) },
                dispose = { (left, right) -> left.fill(0); right.fill(0) }) {
                val left = readNative(first, token)
                try {
                    val right = readNative(second, token)
                    left to right
                } catch (failure: Throwable) { left.fill(0); throw failure }
            }
        }
    }

    override suspend fun preflight(): Unit = dataWork { token -> task(token) { Unit } }

    override suspend fun park(): Unit = withContext(NonCancellable) {
        if (state == SelfOwnedReceiptMembershipState.PARKED || state == SelfOwnedReceiptMembershipState.CLOSED) return@withContext
        val token = work.roomToken(currentCoroutineContext())
            ?: throw NativeHistoryUnavailable(SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE)
        owner.requireReceiptMembershipDataCleanupNative(this@SelfOwnedReceiptMembershipCore, token)
        if (!busy.compareAndSet(false, true)) selfOwnedFail(SelfOwnedInstallationFailureV1.BUSY)
        try {
            parkNative()
            owner.requireReceiptMembershipDataCleanupNative(this@SelfOwnedReceiptMembershipCore, token)
        } catch (failure: Throwable) {
            denied.set(true)
            owner.denyDataUse()
            owner.requestHistoryLifetimeClose()
            throw failure
        } finally { busy.set(false) }
    }

    private fun parkNative() {
        if (state == SelfOwnedReceiptMembershipState.PARKED || state == SelfOwnedReceiptMembershipState.CLOSED) return
        if (state == SelfOwnedReceiptMembershipState.PARKING || state == SelfOwnedReceiptMembershipState.CLOSING || state == SelfOwnedReceiptMembershipState.UNKNOWN) closureUnknown()
        state = SelfOwnedReceiptMembershipState.PARKING
        try {
            for (descriptor in descriptors.toList().asReversed()) {
                descriptor.closeActual()
                descriptors.remove(descriptor)
            }
            parentDescriptor = null; directoryDescriptor = null; fileDescriptor = null
            state = SelfOwnedReceiptMembershipState.PARKED
        } catch (failure: Throwable) { state = SelfOwnedReceiptMembershipState.UNKNOWN; work.nativeClosureUnknown(); throw failure }
    }

    /** Only the lifetime's actual watched terminal cleanup calls this. No active-data guard. */
    override fun closeNative() {
        if (state == SelfOwnedReceiptMembershipState.CLOSED) return
        if (!busy.compareAndSet(false, true)) closureUnknown()
        denied.set(true)
        try {
            parkNative()
            state = SelfOwnedReceiptMembershipState.CLOSING
            if (directoryCreated && !directoryRemoved) {
                val ownedDirectory = requireNotNull(directory)
                val expectedDirectory = requireNotNull(directoryStamp)
                known(requireNotNull(parentStamp).sameDirectory(observe(platform.baseDirectory)))
                known(expectedDirectory.sameDirectory(observe(ownedDirectory)))
                val names = names(active = false)
                known(names.all { it == FILE_NAME })
                if (fileCreated && !fileRemoved) {
                    known(names == listOf(FILE_NAME))
                    val file = platform.child(ownedDirectory, FILE_NAME)
                    val observed = observe(file)
                    platform.requireOwnedFile(observed, expectedDirectory)
                    known(requireNotNull(fileStamp).sameIdentity(observed))
                    platform.remove(file)
                    fileRemoved = true
                    known(platform.observeOrNull(file) == null)
                } else known(names.isEmpty())
                known(names(active = false).isEmpty())
                known(expectedDirectory.sameDirectory(observe(ownedDirectory)))
                platform.remove(ownedDirectory)
                directoryRemoved = true
                known(platform.observeOrNull(ownedDirectory) == null)
            }
            readIdentity = null
            constructionCompleted = false
            state = SelfOwnedReceiptMembershipState.CLOSED
        } catch (failure: Throwable) { state = SelfOwnedReceiptMembershipState.UNKNOWN; work.nativeClosureUnknown(); throw failure }
        finally {
            // Keys are not persisted. Remove ThreadLocal cipher/MAC instances and drop key references.
            receiptAesGcm.remove()
            receiptHmac.remove()
            try { (encryptionKey as? javax.security.auth.Destroyable)?.destroy() } catch (_: Exception) { /* best effort cleanup */ }
            try { (locatorKey as? javax.security.auth.Destroyable)?.destroy() } catch (_: Exception) { /* best effort cleanup */ }
            encryptionKey = null; locatorKey = null
            resourceId?.fill(0); resourceId = null
            noncePrefix?.fill(0); noncePrefix = null
            busy.set(false)
        }
    }

    private fun appendNative(bytes: ByteArray, token: Any): ByteArray {
        input(bytes.size in 1..MAX_BLOCK)
        if (nextSequence == Long.MAX_VALUE || endOffset > Long.MAX_VALUE - HEADER_BYTES - TAG_BYTES - bytes.size)
            selfOwnedFail(SelfOwnedInstallationFailureV1.CAPACITY_EXHAUSTED)
        val sequence = nextSequence++ // Consumed before cipher/provider/IO; never reused on failure.
        val offset = endOffset
        val header = buffer(HEADER_BYTES).putInt(FORMAT).putInt(bytes.size).putLong(sequence).array()
        val aad = aad(offset, sequence, bytes.size)
        val nonce = nonce(sequence)
        var envelope: ByteArray? = null
        var id: ByteArray? = null
        var delivered = false
        try {
            val cipher = requireNotNull(receiptAesGcm.get())
            cipher.init(Cipher.ENCRYPT_MODE, requireNotNull(encryptionKey), GCMParameterSpec(128, nonce))
            cipher.updateAAD(aad)
            val encrypted = cipher.doFinal(bytes).also { envelope = it }
            known(encrypted.size == bytes.size + TAG_BYTES)
            val locator = blockId(offset, sequence).also { id = it }
            writeExact(header, offset, token)
            writeExact(encrypted, offset + HEADER_BYTES, token)
            endOffset = offset + HEADER_BYTES + encrypted.size
            delivered = true
            return locator
        } finally {
            header.fill(0); aad.fill(0); nonce.fill(0); envelope?.fill(0)
            if (!delivered) id?.fill(0)
        }
    }

    private fun readNative(id: ByteArray, token: Any): ByteArray {
        val coordinate = decodeId(id)
        known(coordinate.offset <= endOffset - HEADER_BYTES - TAG_BYTES)
        val header = ByteArray(HEADER_BYTES)
        var envelope: ByteArray? = null
        var associated: ByteArray? = null
        var initialization: ByteArray? = null
        var plaintext: ByteArray? = null
        var delivered = false
        try {
            readExact(header, coordinate.offset, token)
            val decoded = ByteBuffer.wrap(header).order(ByteOrder.BIG_ENDIAN)
            known(decoded.int == FORMAT)
            val size = decoded.int
            known(size in 1..MAX_BLOCK && decoded.long == coordinate.sequence &&
                coordinate.offset <= endOffset - HEADER_BYTES - TAG_BYTES - size)
            val encrypted = ByteArray(size + TAG_BYTES).also { envelope = it }
            readExact(encrypted, coordinate.offset + HEADER_BYTES, token)
            val aad = aad(coordinate.offset, coordinate.sequence, size).also { associated = it }
            val nonce = nonce(coordinate.sequence).also { initialization = it }
            val cipher = requireNotNull(receiptAesGcm.get())
            cipher.init(Cipher.DECRYPT_MODE, requireNotNull(encryptionKey), GCMParameterSpec(128, nonce))
            cipher.updateAAD(aad)
            val value = cipher.doFinal(encrypted).also { plaintext = it }
            known(value.size == size)
            delivered = true
            return value
        } finally {
            header.fill(0); envelope?.fill(0); associated?.fill(0); initialization?.fill(0)
            if (!delivered) plaintext?.fill(0)
        }
    }

    private data class Coordinate(val offset: Long, val sequence: Long)

    private fun decodeId(id: ByteArray): Coordinate {
        input(id.size == ID_BYTES)
        val decoded = ByteBuffer.wrap(id).order(ByteOrder.BIG_ENDIAN)
        val offset = decoded.long
        val sequence = decoded.long
        known(offset >= 0 && sequence in 1L until nextSequence)
        val expected = locatorTag(offset, sequence)
        val supplied = id.copyOfRange(16, ID_BYTES)
        try { known(MessageDigest.isEqual(expected, supplied)) }
        finally { expected.fill(0); supplied.fill(0) }
        return Coordinate(offset, sequence)
    }

    private fun blockId(offset: Long, sequence: Long): ByteArray {
        val tag = locatorTag(offset, sequence)
        return try { buffer(ID_BYTES).putLong(offset).putLong(sequence).put(tag).array() }
        finally { tag.fill(0) }
    }

    private fun locatorTag(offset: Long, sequence: Long): ByteArray {
        val coordinate = buffer(20).putInt(ID_DOMAIN).putLong(offset).putLong(sequence).array()
        return try {
            val mac = requireNotNull(receiptHmac.get())
            mac.init(requireNotNull(locatorKey))
            mac.update(requireNotNull(resourceId))
            val digest = mac.doFinal(coordinate)
            try { digest.copyOf(TAG_BYTES) } finally { digest.fill(0) }
        } finally { coordinate.fill(0) }
    }

    private fun aad(offset: Long, sequence: Long, size: Int): ByteArray = buffer(44)
        .putInt(PAYLOAD_DOMAIN).putInt(FORMAT).putInt(size).putLong(offset).putLong(sequence)
        .put(requireNotNull(resourceId)).array()

    private fun nonce(sequence: Long): ByteArray = buffer(12).put(requireNotNull(noncePrefix)).putLong(sequence).array()

    private fun readExact(bytes: ByteArray, offset: Long, token: Any) {
        var done = 0
        while (done < bytes.size) {
            progressGuard(token)
            val count = requireNotNull(fileDescriptor).preadAt(bytes, done, bytes.size - done, offset + done)
            if (count == SelfOwnedReceiptMembershipHandle.INTERRUPTED) continue
            known(count in 1..(bytes.size - done))
            done += count
            progressGuard(token)
        }
    }

    private fun writeExact(bytes: ByteArray, offset: Long, token: Any) {
        var done = 0
        while (done < bytes.size) {
            progressGuard(token)
            val count = requireNotNull(fileDescriptor).pwriteAt(bytes, done, bytes.size - done, offset + done)
            if (count == SelfOwnedReceiptMembershipHandle.INTERRUPTED) continue
            known(count in 1..(bytes.size - done))
            done += count
            progressGuard(token)
        }
    }

    private fun progressGuard(token: Any) {
        work.requireWatchedRoom(token); work.requireActive()
        if (denied.get() || owner.dataUseDeniedNoIo()) selfOwnedFail(SelfOwnedInstallationFailureV1.NATIVE_RETIRED)
    }

    private suspend fun <T> dataWork(prepare: (Any) -> AndroidOwnedTask<T>): T {
        val token = work.roomToken(currentCoroutineContext())
            ?: throw NativeHistoryUnavailable(SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE)
        try {
            return when (val result = work.run { prepare(token) }) {
                is AndroidOwnedResult.Value -> result.value
                is AndroidOwnedResult.Unavailable -> throw NativeHistoryUnavailable(result.reason)
            }
        } catch (failure: Throwable) {
            // A busy non-admission has not performed native DATA work. Every other failed
            // admitted action, including a final guard/cancellation, retires this resource.
            if ((failure as? NativeHistoryUnavailable)?.reason != SelfOwnedInstallationFailureV1.BUSY) {
                denied.set(true); owner.denyDataUse(); owner.requestHistoryLifetimeClose()
            }
            throw failure
        }
    }

    private fun <T> task(token: Any, clear: () -> Unit = {}, dispose: (T) -> Unit = {},
        body: () -> T): AndroidOwnedTask<T> = object : AndroidOwnedTask<T> {
            override fun execute(): T {
                if (!busy.compareAndSet(false, true)) selfOwnedFail(SelfOwnedInstallationFailureV1.BUSY)
                try {
                    guard(token)
                    val value = body()
                    try { guard(token); return value }
                    catch (failure: Throwable) { dispose(value); throw failure }
                } catch (failure: Throwable) {
                    denied.set(true); owner.denyDataUse(); owner.requestHistoryLifetimeClose()
                    throw failure
                } finally { busy.set(false) }
            }
            override fun discard(value: T) { dispose(value) }
            override fun clearInputs() { clear() }
    }

    private fun guard(token: Any) {
        known(state == SelfOwnedReceiptMembershipState.BUILDING || state == SelfOwnedReceiptMembershipState.PREPARED || state == SelfOwnedReceiptMembershipState.ACTIVE)
        progressGuard(token)
        owner.requireReceiptMembershipDataNative(this)
        checkFootprint(open = true, active = true)
        progressGuard(token)
    }

    private fun checkFootprint(open: Boolean, active: Boolean) {
        val parent = requireNotNull(parentStamp)
        known(parent.sameDirectory(observe(platform.baseDirectory)))
        val ownedDirectory = requireNotNull(directory)
        known(directoryCreated && !directoryRemoved && fileCreated && !fileRemoved)
        val expectedDirectory = requireNotNull(directoryStamp)
        known(expectedDirectory.sameDirectory(observe(ownedDirectory)))
        known(names(active) == listOf(FILE_NAME))
        val observedFile = observe(platform.child(ownedDirectory, FILE_NAME))
        platform.requireOwnedFile(observedFile, expectedDirectory)
        known(requireNotNull(fileStamp).sameIdentity(observedFile) && observedFile.byteSize == endOffset)
        if (open) {
            val openParent = requireNotNull(parentDescriptor)
            val openDirectory = requireNotNull(directoryDescriptor)
            val openFile = requireNotNull(fileDescriptor)
            known(parent.sameDirectory(openParent.stamp()))
            known(expectedDirectory.sameDirectory(openDirectory.stamp()))
            val openedFile = openFile.stamp()
            platform.requireOwnedFile(openedFile, expectedDirectory)
            known(requireNotNull(fileStamp).sameIdentity(openedFile) && openedFile.byteSize == endOffset)
            platform.verifyOpenHandles(openParent, openDirectory, openFile)
        } else known(descriptors.isEmpty())
    }

    private fun names(active: Boolean): List<String> =
        platform.listNames(requireNotNull(directory), 1, active)

    private fun observe(path: String): SelfOwnedReceiptMembershipStamp =
        platform.observeOrNull(path) ?: uncertainState()

    private fun uncertainState(): Nothing = selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
    private fun buffer(bytes: Int): ByteBuffer = ByteBuffer.allocate(bytes).order(ByteOrder.BIG_ENDIAN)
    private fun input(value: Boolean) { if (!value) throw NativeHistoryUnavailable(SelfOwnedInstallationFailureV1.INVALID_INPUT) }
    private fun known(value: Boolean) { if (!value) uncertainState() }
    private fun closureUnknown(): Nothing {
        work.nativeClosureUnknown()
        selfOwnedFail(SelfOwnedInstallationFailureV1.NATIVE_RETIRED)
    }

    private companion object {
        const val DIRECTORY_PREFIX = "ukkera-native-receipt-data-v1-"
        const val FILE_NAME = "blocks.data"
        const val FORMAT = 1
        const val HEADER_BYTES = 16
        const val TAG_BYTES = 16
        const val ID_BYTES = SelfOwnedNativeReceiptMembershipData.BLOCK_ID_BYTES
        const val MAX_BLOCK = SelfOwnedNativeReceiptMembershipData.MAX_BLOCK_BYTES
        const val ID_DOMAIN = 1
        const val PAYLOAD_DOMAIN = 2
        val receiptAesGcm: ThreadLocal<Cipher> = object : ThreadLocal<Cipher>() {
            override fun initialValue(): Cipher = Cipher.getInstance("AES/GCM/NoPadding")
        }
        val receiptHmac: ThreadLocal<Mac> = object : ThreadLocal<Mac>() {
            override fun initialValue(): Mac = Mac.getInstance("HmacSHA256")
        }
    }
}
