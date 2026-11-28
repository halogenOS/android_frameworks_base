/*
 * SPDX-FileCopyrightText: The halogenOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package custom.graphics.fonts

import android.text.TextUtils
import java.util.Objects

/**
 * A use case of text that a font can be set for, such as body text or the clock.
 *
 * @property label the label of this use case, in the system locale
 * @property defaultFamily the font family this use case draws in while no font is selected for it,
 *   or `null` when the device configures none or its font package is missing, see
 *   [FontSelection.getFamilyFor]
 * @see FontSelectionManager.getFontUseCases
 */
class FontUseCase(val kind: Kind, val label: CharSequence, val defaultFamily: String?) {
    /** @property pickerRank the place of this use case in a font picker, lower ranks first */
    enum class Kind(val pickerRank: Int) {
        DISPLAY(pickerRank = 1),
        HEADLINES(pickerRank = 2),
        TITLES(pickerRank = 3),
        LABELS(pickerRank = 4),
        BODY(pickerRank = 5),
        CLOCK(pickerRank = 6);

        companion object {
            init {
                check(entries.distinctBy { it.pickerRank }.size == entries.size) {
                    "Two kinds share a picker rank"
                }
            }
        }
    }

    override fun equals(other: Any?): Boolean =
        other is FontUseCase &&
            kind == other.kind &&
            TextUtils.equals(label, other.label) &&
            defaultFamily == other.defaultFamily

    override fun hashCode(): Int = Objects.hash(kind, label.toString(), defaultFamily)
}
