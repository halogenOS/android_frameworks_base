/*
 * SPDX-FileCopyrightText: The halogenOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.server.fontstores

import android.graphics.fonts.FontStyle
import android.os.FileUtils
import android.text.FontConfig
import android.util.Slog
import java.io.File
import java.io.IOException
import java.nio.channels.FileChannel
import java.nio.file.StandardOpenOption
import java.util.TreeMap

/**
 * The font files a person installed, in [dir]: one directory per font family, named after the
 * SHA-256 digest of the family name.
 *
 * The files are the only record of what is installed. Each file of a family directory is named
 * `<subject>.<generation>`, and the generation counts up within the directory. A font is named
 * after its style, such as `700-1.4`, and a removal marker, such as `removed.5`, drops every file
 * of an earlier generation. Of the fonts written after the newest removal marker, the newest of
 * each style belongs to the family. Apps open the files of a font map by path whenever they need
 * them, so a path never gets other bytes and no file is deleted while the system runs: [load]
 * deletes the files that no longer belong to a family.
 *
 * [staging] runs without the caller's lock. The caller serializes every other call.
 */
class InstalledFontStore(
    private val dir: File,
    private val fontReader: FontReader,
    typefaceCheck: TypefaceCheck,
) {
    val staging = FontFileStaging(File(dir, STAGING_DIR_NAME), fontReader, typefaceCheck)

    /** The fonts of each family by family name, each list sorted by weight and slant. */
    private var families = TreeMap<String, List<MeasuredFont>>()

    val familyNames: Set<String>
        get() = families.keys.toSet()

    fun isEmpty(): Boolean = families.isEmpty()

    operator fun contains(familyName: String): Boolean = familyName in families

    /**
     * Deletes what interrupted installs left and the files that no longer belong to a family, and
     * reads every family.
     */
    fun load() {
        deleteTree(staging.dir)
        families =
            FileUtils.listFilesOrEmpty(dir)
                .filter { it != staging.dir }
                .mapNotNull(::loadFamily)
                .toMap(TreeMap<String, List<MeasuredFont>>())
    }

    /**
     * Installs every font of [staged] into the font family named in it, unless [config] has a
     * family of that name. A font replaces the font of the same style in its family.
     */
    fun install(staged: StagedFonts, config: FontConfig): InstallResult {
        val takenNames = config.familyNames
        val familyNames = LinkedHashSet<String>()
        val refusals = mutableListOf<FontFileRefusal>()
        staged.fonts.forEachIndexed { index, font ->
            try {
                familyNames += installFont(font.getOrThrow(), takenNames)
            } catch (e: FontFileRefusalException) {
                Slog.e(
                    TAG,
                    "Refused font file ${index + 1} of ${staged.fonts.size}: ${e.refusal}",
                    e,
                )
                refusals += e.refusal
            }
        }
        return InstallResult(familyNames.toList(), refusals)
    }

    /** Removes the font family [familyName]. Returns whether it was installed. */
    @Throws(IOException::class)
    fun remove(familyName: String): Boolean {
        if (familyName !in families) return false
        val familyDir = familyDirOf(familyName)
        val nextGeneration = FamilyEntries(familyDir).nextGeneration
        val marker = File(familyDir, EntryName.removalMarker(nextGeneration).toString())
        if (!marker.createNewFile()) {
            throw IOException("Failed to create $marker")
        }
        syncDir(familyDir)
        families.remove(familyName)
        return true
    }

    /**
     * Returns [config] with every installed font family whose name [config] does not use, scaled to
     * the reference font of [sizeReference] in [config].
     */
    fun addFamiliesTo(config: FontConfig, sizeReference: FontSizeReference): FontConfig {
        val takenNames = config.familyNames
        val sizeAdjust = sizeReference.adjustFor(config)
        return config.withNamedFamilies(
            families
                .filterKeys { it !in takenNames }
                .map { (name, fonts) -> namedFamilyListOf(name, sizeAdjust.applyTo(fonts)) }
        )
    }

    private fun installFont(font: StagedFont, takenNames: Set<String>): String {
        if (font.familyName in takenNames) {
            throw FontFileRefusalException(
                FontFileRefusal.FAMILY_NAME_TAKEN,
                "Font family ${font.familyName} exists already",
            )
        }
        refusingWith(FontFileRefusal.MOVE_FAILED) {
            val familyDir = familyDirOf(font.familyName)
            createAppReadableDir(familyDir)
            syncDir(dir)
            val nextGeneration = FamilyEntries(familyDir).nextGeneration
            val file = File(familyDir, EntryName.fontOf(font.style, nextGeneration).toString())
            if (!font.file.renameTo(file)) {
                throw IOException("Failed to rename ${font.file} to $file")
            }
            syncDir(familyDir)
            families[font.familyName] = readFamily(familyDir).fontsByStyle
        }
        return font.familyName
    }

    /**
     * Reads the family in [familyDir], and deletes the files that no longer belong to it, or the
     * directory when no font belongs to it.
     */
    private fun loadFamily(familyDir: File): Pair<String, List<MeasuredFont>>? {
        val entries = FamilyEntries(familyDir)
        val fonts = readFamily(familyDir, entries)
        val keptFiles = fonts.mapTo(HashSet()) { it.measuredFont.font.file }
        val (markers, obsoleteFiles) =
            entries.files.filterNot { it in keptFiles }.partition { it in entries.removalMarkers }
        obsoleteFiles.forEach(::deleteTree)
        // A removal marker goes only after the files it drops, so that they never come back.
        if (obsoleteFiles.none(File::exists)) {
            markers.forEach(::deleteTree)
        }
        if (fonts.isEmpty()) {
            if (!familyDir.delete()) {
                Slog.w(TAG, "Failed to delete $familyDir")
            }
            return null
        }
        return fonts.first().familyName to fonts.fontsByStyle
    }

    /** The fonts that belong to the family in [familyDir]. */
    private fun readFamily(
        familyDir: File,
        entries: FamilyEntries = FamilyEntries(familyDir),
    ): List<StoredFont> = entries.currentFonts.mapNotNull { readStoredFont(it, familyDir) }

    private fun readStoredFont(file: File, familyDir: File): StoredFont? =
        try {
            val contents = fontReader.readFontFile(file)
            val familyName = contents.familyName
            if (familyName == null || familyDirOf(familyName) != familyDir) {
                throw IOException("Font file of another family")
            }
            StoredFont(familyName, contents.measuredFont)
        } catch (e: IOException) {
            Slog.e(TAG, "Skipping installed font file $file", e)
            null
        }

    @Throws(IOException::class)
    private fun familyDirOf(familyName: String): File =
        File(dir, sha256DigestOf(familyName.toByteArray()))
}

private data class StoredFont(val familyName: String, val measuredFont: MeasuredFont)

private val List<StoredFont>.fontsByStyle: List<MeasuredFont>
    get() = map { it.measuredFont }.sortedWith(STYLE_ORDER)

/** The files of a family directory, read by the names they were written under. */
private class FamilyEntries(familyDir: File) {
    val files: List<File> = FileUtils.listFilesOrEmpty(familyDir).asList()

    private val namedFiles: List<Pair<File, EntryName>> =
        files.mapNotNull { file -> EntryName.parse(file.name)?.let { file to it } }

    private val namedMarkers = namedFiles.filter { (_, name) -> name.isRemovalMarker }

    val removalMarkers: Set<File> = namedMarkers.mapTo(HashSet()) { it.first }

    private val lastRemoval: Int = namedMarkers.maxOfOrNull { it.second.generation } ?: 0

    /** Of the fonts written after the newest removal marker, the newest of each style. */
    val currentFonts: List<File> =
        namedFiles
            .filter { (_, name) -> !name.isRemovalMarker && name.generation > lastRemoval }
            .groupBy { (_, name) -> name.subject }
            .values
            .map { written -> written.maxBy { it.second.generation }.first }

    val nextGeneration: Int = (namedFiles.maxOfOrNull { it.second.generation } ?: 0) + 1
}

/** The name `<subject>.<generation>` of a file in a family directory. */
private data class EntryName(val subject: String, val generation: Int) {
    val isRemovalMarker: Boolean
        get() = subject == REMOVAL_MARKER

    override fun toString() = "$subject.$generation"

    companion object {
        fun fontOf(style: FontStyle, generation: Int) =
            EntryName("${style.weight}-${style.slant}", generation)

        fun removalMarker(generation: Int) = EntryName(REMOVAL_MARKER, generation)

        /** Reads [name], or returns null for a name that the store never writes. */
        fun parse(name: String): EntryName? {
            val generation = name.substringAfterLast('.', "").toIntOrNull() ?: return null
            return EntryName(name.substringBeforeLast('.'), generation).takeIf {
                it.toString() == name &&
                    generation > 0 &&
                    (it.isRemovalMarker || FONT_SUBJECT.matches(it.subject))
            }
        }
    }
}

@Throws(IOException::class)
private fun syncDir(dir: File) =
    FileChannel.open(dir.toPath(), StandardOpenOption.READ).use { it.force(true) }

private val STYLE_ORDER = compareBy<MeasuredFont>({ it.font.style.weight }, { it.font.style.slant })

private val FONT_SUBJECT = Regex("[0-9]+-[0-9]+")

private const val TAG = "InstalledFontStore"
private const val STAGING_DIR_NAME = "staging"
private const val REMOVAL_MARKER = "removed"
