package com.ukkera.pos.android.files;

import com.ukkera.pos.security.AndroidNativeDirectoryCursor;
import com.ukkera.pos.security.AndroidNativeFilePort;
import java.io.FileDescriptor;
import java.io.IOException;

/**
 * ServiceLoader adapter binding the JNI {@link AndroidNativeFiles} implementation to
 * `:core:security`'s {@link AndroidNativeFilePort} without any core -> adapter dependency.
 */
public final class AndroidNativeFilesPortProvider implements AndroidNativeFilePort {
    @Override
    public FileDescriptor open(String path, int flags, int mode) {
        try {
            return AndroidNativeFiles.open(path, flags, mode);
        } catch (IOException | android.system.ErrnoException failure) {
            throw sneakyThrow(failure);
        }
    }

    @Override
    public void close(FileDescriptor descriptor) {
        try {
            AndroidNativeFiles.close(descriptor);
        } catch (IOException | android.system.ErrnoException failure) {
            throw sneakyThrow(failure);
        }
    }

    @Override
    public int statusFlags(FileDescriptor descriptor) {
        try {
            return AndroidNativeFiles.statusFlags(descriptor);
        } catch (IOException | android.system.ErrnoException failure) {
            throw sneakyThrow(failure);
        }
    }

    @Override
    public boolean closeOnExec(FileDescriptor descriptor) {
        try {
            return AndroidNativeFiles.closeOnExec(descriptor);
        } catch (IOException | android.system.ErrnoException failure) {
            throw sneakyThrow(failure);
        }
    }

    @Override
    public void moveNoReplace(
            FileDescriptor sourceDirectory,
            String source,
            FileDescriptor targetDirectory,
            String target
    ) {
        try {
            AndroidNativeFiles.moveNoReplace(sourceDirectory, source, targetDirectory, target);
        } catch (IOException | android.system.ErrnoException failure) {
            throw sneakyThrow(failure);
        }
    }

    @Override
    public AndroidNativeDirectoryCursor openDirectory(String path) {
        try {
            return AndroidNativeFiles.openDirectory(path);
        } catch (IOException | android.system.ErrnoException failure) {
            throw sneakyThrow(failure);
        }
    }

    @SuppressWarnings("unchecked")
    private static <E extends Throwable> RuntimeException sneakyThrow(Throwable failure) throws E {
        throw (E) failure;
    }
}
