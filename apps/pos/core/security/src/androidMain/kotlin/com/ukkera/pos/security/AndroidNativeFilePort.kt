package com.ukkera.pos.security

import java.io.FileDescriptor
import java.io.IOException
import java.util.ServiceLoader
import kotlin.concurrent.Volatile

/**
 * Core-owned Android native file descriptor port so `:core:security` never depends on
 * `:adapters:android-native-files`. The JNI adapter implements and registers this port via
 * `META-INF/services/com.ukkera.pos.security.AndroidNativeFilePort`.
 */
public open class AndroidNativeFileClosureUncertainException : IOException {
    public constructor(message: String) : super(message)
    public constructor(message: String, cause: Throwable?) : super(message, cause)
}

public interface AndroidNativeDirectoryCursor : AutoCloseable {
    @Throws(Exception::class)
    public fun nextName(): String?
}

public interface AndroidNativeFilePort {
    @Throws(Exception::class)
    public fun open(path: String, flags: Int, mode: Int): FileDescriptor
    @Throws(Exception::class)
    public fun close(descriptor: FileDescriptor)
    @Throws(Exception::class)
    public fun statusFlags(descriptor: FileDescriptor): Int
    @Throws(Exception::class)
    public fun closeOnExec(descriptor: FileDescriptor): Boolean
    @Throws(Exception::class)
    public fun moveNoReplace(
        sourceDirectory: FileDescriptor,
        source: String,
        targetDirectory: FileDescriptor,
        target: String,
    )
    @Throws(Exception::class)
    public fun openDirectory(path: String): AndroidNativeDirectoryCursor
}

public object AndroidNativeFilePorts {
    @Volatile
    private var overridePort: AndroidNativeFilePort? = null

    private val discovered: AndroidNativeFilePort? by lazy {
        ServiceLoader.load(AndroidNativeFilePort::class.java, AndroidNativeFilePort::class.java.classLoader)
            .firstOrNull()
    }

    public fun register(port: AndroidNativeFilePort) {
        overridePort = port
    }

    public fun current(): AndroidNativeFilePort =
        overridePort
            ?: discovered
            ?: throw IOException("native.file.port.unavailable")
}
