/*
 * SPDX-FileCopyrightText: The halogenOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.server.fontstores

import android.graphics.fonts.FontStyle
import android.os.ParcelFileDescriptor
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.nio.file.Files

/**
 * Copies font files into [dir] and checks them, ready for [InstalledFontStore.install]. Runs on any
 * thread, without the lock that serializes the store.
 */
class FontFileStaging
internal constructor(
    internal val dir: File,
    private val fontReader: FontReader,
    private val typefaceCheck: TypefaceCheck,
) {
    /**
     * Copies every file of [fontFiles] into a directory of its own and checks it. The caller closes
     * [fontFiles].
     */
    @Throws(IOException::class)
    fun stage(fontFiles: List<ParcelFileDescriptor>): StagedFonts {
        val batchDir =
            Files.createTempDirectory(Files.createDirectories(dir.toPath()), BATCH_PREFIX).toFile()
        return StagedFonts(
            batchDir,
            fontFiles.mapIndexed { index, fontFile ->
                try {
                    Result.success(stageFile(fontFile, File(batchDir, index.toString())))
                } catch (e: FontFileRefusalException) {
                    Result.failure(e)
                }
            },
        )
    }

    private fun stageFile(fontFile: ParcelFileDescriptor, file: File): StagedFont {
        refusingWith(FontFileRefusal.COPY_FAILED) {
            writeAppReadableFile(file, FileInputStream(fontFile.fileDescriptor))
            fontFile.checkError()
        }
        val contents = refusingWith(FontFileRefusal.NOT_A_FONT) { fontReader.readFontFile(file) }
        val familyName =
            contents.familyName?.takeIf { it.isNotEmpty() }
                ?: throw FontFileRefusalException(
                    FontFileRefusal.FAMILY_NAME_MISSING,
                    "Family name missing from $file",
                )
        try {
            typefaceCheck.tryToCreateTypeface(file)
        } catch (t: Throwable) {
            throw FontFileRefusalException(FontFileRefusal.NO_TYPEFACE, t.message, t)
        }
        return StagedFont(file, familyName, contents.measuredFont.font.style)
    }
}

/** The font files of one [FontFileStaging.stage] call. Closing deletes the files not installed. */
class StagedFonts
internal constructor(private val dir: File, internal val fonts: List<Result<StagedFont>>) :
    AutoCloseable {
    override fun close() = deleteTree(dir)
}

internal data class StagedFont(val file: File, val familyName: String, val style: FontStyle)

private const val BATCH_PREFIX = "fonts"
