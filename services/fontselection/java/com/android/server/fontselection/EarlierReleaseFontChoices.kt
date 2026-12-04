/*
 * SPDX-FileCopyrightText: The halogenOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.server.fontselection

import android.util.AtomicFile
import android.util.Slog
import android.util.Xml
import com.android.modules.utils.TypedXmlPullParser
import custom.graphics.fonts.FontSelection
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.util.function.Function
import java.util.function.IntConsumer
import java.util.function.Predicate
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserException

/**
 * The font family that each user chose in the release before [StoredFontSelection], and the font
 * families that people installed in it. That release kept both in the config file of the font
 * updater, and stored its default family, `adwaita-sans`, as the choice of every user who chose
 * none. No font package replaces that family, on purpose, so that those users get the default of
 * this release.
 */
class EarlierReleaseFontChoices
private constructor(
    private val familyByUser: Map<Int, String>,
    private val installedFamilies: Set<String>,
) {
    fun isEmpty(): Boolean = familyByUser.isEmpty()

    /**
     * Moves the choice of each user of [userIds] into [selection] as the font for all text, unless
     * the user chose there already, and removes the overlay through which that release drew it.
     * Returns whether every choice moved: the choices may be deleted only then, so that the next
     * boot tries again otherwise.
     */
    fun moveInto(
        selection: StoredFontSelection,
        userIds: IntArray,
        isInstalled: Predicate<String>,
        replacementOf: Function<String, String?>,
        removeOverlay: IntConsumer,
    ): Boolean =
        userIds
            .filter { it in familyByUser }
            .map { userId ->
                removeOverlay.accept(userId)
                moveChoice(
                    selection,
                    userId,
                    familyByUser.getValue(userId),
                    isInstalled,
                    replacementOf,
                )
            }
            .all { it }

    private fun moveChoice(
        selection: StoredFontSelection,
        userId: Int,
        earlierFamily: String,
        isInstalled: Predicate<String>,
        replacementOf: Function<String, String?>,
    ): Boolean {
        if (selection.hasStoredChoice(userId)) {
            Slog.i(TAG, "Dropping font $earlierFamily of user $userId, who chose in this release")
            return true
        }
        val family = findFamilyFor(earlierFamily, isInstalled, replacementOf)
        if (family == null) {
            Slog.i(TAG, "Dropping font $earlierFamily of user $userId, as no font replaces it")
            return true
        }
        if (!selection.write(userId, FontSelection.forAllText(family))) {
            Slog.e(TAG, "Failed to move font $earlierFamily of user $userId to $family")
            return false
        }
        Slog.i(TAG, "Moved font $earlierFamily of user $userId to $family")
        return true
    }

    /**
     * The font family of this release for [earlierFamily]. A family that people installed stays, so
     * that it applies again once it is installed again.
     */
    private fun findFamilyFor(
        earlierFamily: String,
        isInstalled: Predicate<String>,
        replacementOf: Function<String, String?>,
    ): String? =
        earlierFamily.takeIf(isInstalled::test)
            ?: replacementOf.apply(earlierFamily)
            ?: earlierFamily.takeIf { it in installedFamilies }

    companion object {
        private const val TAG = "EarlierReleaseFontChoices"

        // The format of the config file in that release.
        private const val ROOT_TAG = "fontConfig"
        private const val CHOICE_TAG = "activeCustomFamilyForUser"
        private const val CHOICE_USER_ATTRIBUTE = "userId"
        private const val CHOICE_FAMILY_ATTRIBUTE = "value"
        private const val INSTALLED_FAMILY_TAG = "customFamily"
        private const val INSTALLED_FAMILY_NAME_ATTRIBUTE = "name"

        @JvmField val EMPTY = EarlierReleaseFontChoices(emptyMap(), emptySet())

        /** Reads the choices from [configFile], or none when it is missing or does not parse. */
        @JvmStatic
        fun read(configFile: File): EarlierReleaseFontChoices =
            try {
                AtomicFile(configFile).openRead().use { parse(Xml.resolvePullParser(it)) }
            } catch (_: FileNotFoundException) {
                EMPTY
            } catch (e: IOException) {
                readNone(configFile, e)
            } catch (e: XmlPullParserException) {
                readNone(configFile, e)
            }

        private fun readNone(configFile: File, e: Exception): EarlierReleaseFontChoices {
            Slog.e(TAG, "Moving no font choices, as $configFile cannot be read", e)
            return EMPTY
        }

        private fun parse(parser: TypedXmlPullParser): EarlierReleaseFontChoices {
            val familyByUser = mutableMapOf<Int, String>()
            val installedFamilies = mutableSetOf<String>()
            while (parser.next() != XmlPullParser.END_DOCUMENT) {
                if (parser.eventType != XmlPullParser.START_TAG) continue
                when {
                    parser.depth == 1 && parser.name != ROOT_TAG -> return EMPTY
                    parser.depth != 2 -> continue
                    parser.name == CHOICE_TAG -> {
                        val userId = parser.getAttributeInt(null, CHOICE_USER_ATTRIBUTE, -1)
                        val family = parser.getAttributeValue(null, CHOICE_FAMILY_ATTRIBUTE)
                        if (userId >= 0 && !family.isNullOrEmpty()) {
                            familyByUser[userId] = family
                        }
                    }
                    parser.name == INSTALLED_FAMILY_TAG ->
                        parser
                            .getAttributeValue(null, INSTALLED_FAMILY_NAME_ATTRIBUTE)
                            ?.let(installedFamilies::add)
                }
            }
            return EarlierReleaseFontChoices(familyByUser, installedFamilies)
        }
    }
}
