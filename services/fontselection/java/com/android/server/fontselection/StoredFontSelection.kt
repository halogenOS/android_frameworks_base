/*
 * SPDX-FileCopyrightText: The halogenOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.server.fontselection

import android.content.ContentResolver
import android.net.Uri
import android.os.Binder
import android.os.Bundle
import android.provider.Settings
import android.util.Slog
import custom.graphics.fonts.FontSelection
import custom.graphics.fonts.FontUseCase.Kind
import org.json.JSONException
import org.json.JSONObject

/**
 * The font selection of each user, stored in [Settings.Secure.CUSTOM_FONT_SELECTION] as a JSON
 * object: `{"all": family}` for all text, or the font family of each [Kind] by its stored key.
 */
class StoredFontSelection(private val contentResolver: ContentResolver) {
    fun read(userId: Int): FontSelection =
        Binder.withCleanCallingIdentity<String?> {
                Settings.Secure.getStringForUser(contentResolver, SETTING, userId)
            }
            ?.let { parse(it) } ?: FontSelection.EMPTY

    /**
     * Stores the selection of [userId], and returns whether that worked. The empty selection clears
     * the stored value.
     */
    fun write(userId: Int, selection: FontSelection): Boolean =
        Binder.withCleanCallingIdentity<Boolean> {
            Settings.Secure.putStringForUser(contentResolver, SETTING, selection.toJson(), userId)
        }

    /**
     * Whether [userId] has a value under [SETTING], readable or not, or a font family under
     * [SINGLE_FONT_SETTING], where [moveSingleFontSetting] treats an empty value as none.
     */
    fun hasStoredChoice(userId: Int): Boolean =
        Binder.withCleanCallingIdentity<Boolean> {
            Settings.Secure.getStringForUser(contentResolver, SETTING, userId) != null ||
                !Settings.Secure.getStringForUser(contentResolver, SINGLE_FONT_SETTING, userId)
                    .isNullOrEmpty()
        }

    /**
     * Moves the font that [userId] has under [SINGLE_FONT_SETTING] into [SETTING] as the font for
     * all text, replacing the selection there, and deletes the old setting. A value there only
     * appears through an upgrade or the restore of an old backup, both the user's latest act. An
     * empty value is only deleted.
     */
    fun moveSingleFontSetting(userId: Int) {
        val family =
            Settings.Secure.getStringForUser(contentResolver, SINGLE_FONT_SETTING, userId) ?: return
        if (
            family.isNotEmpty() &&
                !Settings.Secure.putStringForUser(
                    contentResolver,
                    SETTING,
                    FontSelection.forAllText(family).toJson(),
                    userId,
                )
        ) {
            Slog.w(TAG, "Keeping $SINGLE_FONT_SETTING of user $userId, as storing $SETTING failed")
            return
        }
        val deleteResultWithSettingsProviderPrivateKeys =
            contentResolver.call(
                Settings.Secure.CONTENT_URI,
                Settings.CALL_METHOD_DELETE_SECURE,
                SINGLE_FONT_SETTING,
                Bundle().apply { putInt(Settings.CALL_METHOD_USER_KEY, userId) },
            )
        if (
            Settings.Secure.getStringForUser(contentResolver, SINGLE_FONT_SETTING, userId) != null
        ) {
            Slog.w(TAG, "$SINGLE_FONT_SETTING of user $userId is still there after deleting it")
        }
    }

    companion object {
        private const val TAG = "StoredFontSelection"
        private const val SETTING = Settings.Secure.CUSTOM_FONT_SELECTION
        private const val ALL_TEXT_KEY = "all"

        /**
         * The setting of earlier builds that held one font family for all text, which a restore of
         * their backups still writes.
         */
        private const val SINGLE_FONT_SETTING = Settings.Secure.CUSTOM_FONT_FAMILY

        @JvmField val SELECTION_URI: Uri = Settings.Secure.getUriFor(SETTING)
        @JvmField val SINGLE_FONT_URI: Uri = Settings.Secure.getUriFor(SINGLE_FONT_SETTING)

        private val Kind.storedKey: String
            get() =
                when (this) {
                    Kind.DISPLAY -> "display"
                    Kind.HEADLINES -> "headlines"
                    Kind.TITLES -> "titles"
                    Kind.LABELS -> "labels"
                    Kind.BODY -> "body"
                    Kind.CLOCK -> "clock"
                }

        private val kindByStoredKey: Map<String, Kind> =
            Kind.entries
                .associateBy { it.storedKey }
                .also { check(it.size == Kind.entries.size) { "Two kinds share a stored key" } }

        private fun FontSelection.toJson(): String? =
            if (isEmpty) null
            else
                JSONObject(
                        allTextFamily?.let { mapOf(ALL_TEXT_KEY to it) }
                            ?: useCaseFamilies.mapKeys { (kind, _) -> kind.storedKey }
                    )
                    .toString()

        /**
         * Reads [stored], leaving out the keys that name no use case and the values that are no
         * font family name, so that part draws in its default.
         */
        private fun parse(stored: String): FontSelection {
            val json =
                try {
                    JSONObject(stored)
                } catch (e: JSONException) {
                    Slog.w(TAG, "Using the default fonts, as the font selection does not parse", e)
                    return FontSelection.EMPTY
                }
            val allTextFamily = json.opt(ALL_TEXT_KEY) as? String
            val useCaseKeys =
                json.keys().asSequence().filterNot { allTextFamily != null && it == ALL_TEXT_KEY }
            val entryByKey =
                useCaseKeys.associateWith { key ->
                    kindByStoredKey[key]?.let { kind ->
                        (json.opt(key) as? String)?.let { kind to it }
                    }
                }
            val unreadable = entryByKey.filterValues { it == null }.keys
            if (unreadable.isNotEmpty()) {
                Slog.w(TAG, "Using the default fonts for $unreadable: unknown key or no family")
            }
            return allTextFamily?.let { FontSelection.forAllText(it) }
                ?: FontSelection.forUseCases(entryByKey.values.filterNotNull().toMap())
        }
    }
}
