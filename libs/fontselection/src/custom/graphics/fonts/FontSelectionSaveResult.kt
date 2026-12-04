/*
 * SPDX-FileCopyrightText: The halogenOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package custom.graphics.fonts

import android.os.Parcel
import android.os.Parcelable
import custom.graphics.fonts.extensions.android.os.readEnumByName
import custom.graphics.fonts.extensions.android.os.writeEnumName

/** The outcome of [IFontSelectionManager.setFontSelection]. */
enum class FontSelectionSaveResult : Parcelable {
    SAVED,

    /** A font family of the selection is not installed. Nothing was saved. */
    FONT_NOT_INSTALLED,

    /** Storing the selection failed. */
    STORING_FAILED;

    override fun describeContents() = 0

    override fun writeToParcel(dest: Parcel, flags: Int) = dest.writeEnumName(this)

    companion object {
        @JvmField
        val CREATOR: Parcelable.Creator<FontSelectionSaveResult> =
            object : Parcelable.Creator<FontSelectionSaveResult> {
                override fun createFromParcel(source: Parcel): FontSelectionSaveResult =
                    source.readEnumByName()

                override fun newArray(size: Int) = arrayOfNulls<FontSelectionSaveResult>(size)
            }
    }
}
