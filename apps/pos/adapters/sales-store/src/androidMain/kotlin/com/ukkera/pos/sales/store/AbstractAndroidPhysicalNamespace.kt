package com.ukkera.pos.sales.store

import android.app.Application
import android.content.pm.ApplicationInfo
import android.os.Build
import android.os.Process
import android.os.UserManager
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import com.ukkera.pos.android.files.AndroidNativeFiles
import com.ukkera.pos.security.AndroidNativeKeyPolicy
import java.io.File

/**
 * Shared Android UID/PID/user-unlocked, canonical `dataDir`, private directory descriptor
 * ownership, exclusive 0700 leaf provisioning, census verification, and reverse teardown for
 * both Original and Distributed Android physical namespaces.
 */
internal abstract class AbstractAndroidPhysicalNamespace(
    protected val application: Application,
    protected val enroll: Boolean,
) : OriginalPhysicalNativeNamespace {
    protected val uid: Int = Process.myUid()
    protected val pid: Int = Process.myPid()
    protected val directories: LinkedHashMap<File, OriginalPhysicalDirectory> = linkedMapOf()
    protected var data: File? = null
    protected var closing: Boolean = false
    private var closeResult: LocalPhysicalSpoolClose? = null

    protected abstract fun requireRoleProcessCurrent()

    protected fun requireProcessCurrent() {
        check(!closing && !Thread.currentThread().isInterrupted &&
            Build.VERSION.SDK_INT >= AndroidNativeKeyPolicy.MINIMUM_ANDROID_API &&
            Process.myUid() == uid && Process.myPid() == pid && uid == application.applicationInfo.uid &&
            application.applicationContext === application && !application.isDeviceProtectedStorage &&
            application.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE == 0)
        check(application.getSystemService(UserManager::class.java)?.isUserUnlocked == true)
        requireRoleProcessCurrent()
        data?.let { check(application.dataDir.canonicalFile == it) }
    }

    override fun requireCurrent() {
        requireProcessCurrent()
        directories.values.forEach { it.requireCurrent(uid) }
    }

    protected fun holdDirect(path: File, role: OriginalPhysicalDirectoryRole): OriginalPhysicalDirectory {
        check(path.isAbsolute && path.absoluteFile == path.canonicalFile && path !in directories)
        val directory = OriginalPhysicalDirectory(path, role)
        directories[path] = directory // own the descriptor slot before native acquisition
        directory.open(uid)
        return directory
    }

    protected fun hold(path: File, role: OriginalPhysicalDirectoryRole) {
        requireCurrent()
        holdDirect(path, role)
        requireCurrent()
    }

    protected fun create(path: File, parent: File) {
        requireCurrent()
        check(enroll && absent(path) && path.parentFile == parent)
        val heldParent = checkNotNull(directories[parent])
        heldParent.requireCurrent(uid)
        Os.mkdir(path.path, 0x1c0) // exclusive 0700; no mkdirs/repair/fallback
        hold(path, OriginalPhysicalDirectoryRole.PRIVATE)
        directories.getValue(path).force(uid)
        heldParent.force(uid)
        requireCurrent()
    }

    /** Exclusive enrollment of all 130 leaf directories in one O(N) bracketed cut. */
    protected fun createLeaves(role: File, leaves: List<String>) {
        requireCurrent()
        val heldParent = checkNotNull(directories[role])
        for (name in leaves) {
            requireProcessCurrent()
            heldParent.requireCurrent(uid)
            val leaf = File(role, name)
            check(enroll && absent(leaf) && leaf.parentFile == role)
            Os.mkdir(leaf.path, 0x1c0) // exclusive 0700; no mkdirs/repair/fallback
            val heldLeaf = holdDirect(leaf, OriginalPhysicalDirectoryRole.PRIVATE)
            heldLeaf.requireCurrent(uid)
        }
        // One fsync on the exclusively-owned parent directory durably commits all 130 new empty
        // leaf directory entries on ext4/f2fs without 130 sequential empty-directory eMMC stalls.
        heldParent.force(uid)
        requireCurrent()
    }

    /** Existing-only hold of all 130 leaf directories in one O(N) bracketed cut. */
    protected fun holdExistingLeaves(role: File, leaves: List<String>) {
        requireCurrent()
        val heldParent = checkNotNull(directories[role])
        for (name in leaves) {
            requireProcessCurrent()
            heldParent.requireCurrent(uid)
            val heldLeaf = holdDirect(File(role, name), OriginalPhysicalDirectoryRole.PRIVATE)
            heldLeaf.requireCurrent(uid)
        }
        requireCurrent()
    }

    /** Verifies all newly enrolled leaf directories are empty in one O(N) bracketed cut. */
    protected fun requireEmptyLeaves(role: File, leaves: List<String>) {
        requireCurrent()
        val heldParent = checkNotNull(directories[role])
        for (name in leaves) {
            requireProcessCurrent()
            heldParent.requireCurrent(uid)
            requireEntriesSingle(File(role, name), emptySet())
        }
        requireCurrent()
    }

    protected fun requireCensusLeaves(role: File, census: LocalPhysicalCatalogueNativeCensus) {
        requireCurrent()
        val heldRole = checkNotNull(directories[role])
        val namesByDirectory = buildMap {
            put("anchor", census.anchorFilenames)
            put("catalogue", census.catalogueFilenames)
            for (index in 0 until LocalPhysicalJournalFormatV1.CATALOGUE_ENTRIES) {
                put(androidPhysicalSlotName(index), census.journalFilenames[index] ?: emptySet())
            }
        }
        for ((name, expected) in namesByDirectory) {
            requireProcessCurrent()
            heldRole.requireCurrent(uid)
            requireEntriesSingle(File(role, name), expected)
        }
        requireCurrent()
    }

    protected fun requireEntriesSingle(path: File, expected: Set<String>) {
        val directory = checkNotNull(directories[path])
        directory.requireCurrent(uid)
        val names = mutableSetOf<String>()
        try {
            AndroidNativeFiles.openDirectory(path.path).use { cursor ->
                while (true) {
                    val name = cursor.nextName() ?: break
                    check(names.size < expected.size && name in expected && names.add(name))
                }
            }
        } catch (failure: Throwable) {
            if (failure is AndroidNativeFiles.ClosureUncertainException ||
                failure.suppressed.any { it is AndroidNativeFiles.ClosureUncertainException }) directory.markClosureUncertain()
            throw failure
        }
        check(names == expected)
        directory.requireCurrent(uid)
    }

    protected fun requireEntries(path: File, expected: Set<String>) {
        requireCurrent()
        requireEntriesSingle(path, expected)
        requireCurrent()
    }

    protected fun absent(path: File): Boolean = try {
        Os.lstat(path.path)
        false
    } catch (missing: ErrnoException) {
        if (missing.errno == OsConstants.ENOENT) true else throw missing
    }

    override fun close(): LocalPhysicalSpoolClose {
        closeResult?.let { return it }
        closing = true
        var complete = true
        for (actual in directories.values.toList().asReversed()) {
            if (actual.close() != LocalPhysicalSpoolClose.CLOSED) complete = false
        }
        return (if (complete) LocalPhysicalSpoolClose.CLOSED else LocalPhysicalSpoolClose.HELD).also { closeResult = it }
    }
}

internal fun androidPhysicalSlotName(index: Int): String = "slot-${index.toString().padStart(3, '0')}"

internal fun androidPhysicalLeafNames(): List<String> =
    listOf("anchor", "catalogue") + (0 until LocalPhysicalJournalFormatV1.CATALOGUE_ENTRIES).map(::androidPhysicalSlotName)
