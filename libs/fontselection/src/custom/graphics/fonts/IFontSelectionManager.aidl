/*
 * SPDX-FileCopyrightText: The halogenOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package custom.graphics.fonts;

import custom.graphics.fonts.FontSelection;
import custom.graphics.fonts.FontSelectionSaveResult;
import custom.graphics.fonts.FontUseCaseInfo;

/**
 * Reads and saves the font selection of the calling user: one font for all text, or a font for
 * each use case of text. system_server registers it under its descriptor, and FontSelectionManager
 * calls it. Every method needs the INSTALL_CUSTOM_FONTS permission.
 */
interface IFontSelectionManager {
    /** The use cases of text that a font can be set for, in the order a font picker lists them. */
    List<FontUseCaseInfo> getFontUseCases();

    /**
     * The font selection of the calling user as stored, leaving out the font families that are no
     * longer installed.
     */
    FontSelection getFontSelection();

    /**
     * Saves the font selection of the calling user, which the system applies to all text through a
     * font overlay. FontSelection.EMPTY brings back the default font of every use case.
     */
    FontSelectionSaveResult setFontSelection(in FontSelection selection);
}
