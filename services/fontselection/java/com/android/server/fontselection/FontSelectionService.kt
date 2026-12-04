/*
 * SPDX-FileCopyrightText: The halogenOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.server.fontselection

import android.Manifest
import android.content.Context
import android.os.UserHandle
import android.util.Slog
import custom.graphics.fonts.FontSelection
import custom.graphics.fonts.FontSelectionSaveResult
import custom.graphics.fonts.FontUseCase.Kind
import custom.graphics.fonts.FontUseCaseInfo
import custom.graphics.fonts.IFontSelectionManager
import java.util.function.IntFunction
import java.util.function.Predicate
import java.util.function.Supplier

/**
 * The service behind [IFontSelectionManager], which system_server registers under its descriptor.
 * It reads the selection of a user through [readInstalledSelection], which leaves out the font
 * families that [isFamilyInstalled] does not accept, and saves it into [storedSelection].
 */
class FontSelectionService(
    private val context: Context,
    private val storedSelection: StoredFontSelection,
    private val readInstalledSelection: IntFunction<FontSelection>,
    private val isFamilyInstalled: Predicate<String>,
    private val defaultFamilies: Supplier<Map<Kind, String>>,
) : IFontSelectionManager.Stub() {
    override fun getFontUseCases(): List<FontUseCaseInfo> {
        enforceInstallCustomFonts()
        return FontUseCaseResources.listFontUseCaseInfos(defaultFamilies.get())
    }

    override fun getFontSelection(): FontSelection {
        enforceInstallCustomFonts()
        return readInstalledSelection.apply(UserHandle.getCallingUserId())
    }

    override fun setFontSelection(selection: FontSelection?): FontSelectionSaveResult {
        enforceInstallCustomFonts()
        requireNotNull(selection) { "No font selection given" }
        selection.families
            .firstOrNull { !isFamilyInstalled.test(it) }
            ?.let { family ->
                Slog.e(TAG, "Font family not installed: $family")
                return FontSelectionSaveResult.FONT_NOT_INSTALLED
            }
        val userId = UserHandle.getCallingUserId()
        if (!storedSelection.write(userId, selection)) {
            Slog.e(TAG, "Failed to save the font selection of user $userId")
            return FontSelectionSaveResult.STORING_FAILED
        }
        return FontSelectionSaveResult.SAVED
    }

    private fun enforceInstallCustomFonts() =
        context.enforceCallingOrSelfPermission(Manifest.permission.INSTALL_CUSTOM_FONTS, null)

    private companion object {
        const val TAG = "FontSelectionService"
    }
}
