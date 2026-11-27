/*
 * SPDX-FileCopyrightText: The halogenOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

@file:JvmName("FontStoreFiles")

package com.android.server.fontstores

import android.os.FileUtils
import android.system.ErrnoException
import android.system.Os
import android.util.PackageUtils
import android.util.Slog
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream

/** Creates [dir] unless it exists, with the mode that lets apps open the files in it. */
@Throws(IOException::class)
fun createAppReadableDir(dir: File) {
    if (!dir.mkdir() && !dir.isDirectory) {
        throw IOException("Failed to create $dir")
    }
    chmod(dir, DIR_MODE)
}

/** Writes [contents] to [file], synced to disk, with the mode that lets apps open it. */
@Throws(IOException::class)
fun writeAppReadableFile(file: File, contents: InputStream) {
    FileOutputStream(file).use { out ->
        FileUtils.copy(contents, out)
        out.fd.sync()
    }
    chmod(file, FILE_MODE)
}

/** Deletes [file] with everything in it, and logs a failure. */
fun deleteTree(file: File) {
    if (!FileUtils.deleteContentsAndDir(file) && file.exists()) {
        Slog.w(TAG, "Failed to delete $file")
    }
}

/** The SHA-256 digest of [bytes] in hex, which names a directory of a font store. */
@Throws(IOException::class)
fun sha256DigestOf(bytes: ByteArray): String =
    PackageUtils.computeSha256Digest(bytes) ?: throw IOException("SHA-256 is unavailable")

private fun chmod(file: File, mode: Int) {
    try {
        Os.chmod(file.path, mode)
    } catch (e: ErrnoException) {
        throw e.rethrowAsIOException()
    }
}

private const val TAG = "FontStoreFiles"

/** Lets every app open a stored file by path, without listing the directories. */
private const val DIR_MODE = FileUtils.S_IRWXU or FileUtils.S_IXGRP or FileUtils.S_IXOTH
private const val FILE_MODE = FileUtils.S_IRUSR or FileUtils.S_IRGRP or FileUtils.S_IROTH
