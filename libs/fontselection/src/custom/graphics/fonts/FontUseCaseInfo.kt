/*
 * SPDX-FileCopyrightText: The halogenOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package custom.graphics.fonts

import android.annotation.StringRes
import android.content.res.Resources
import android.os.Parcel
import android.os.Parcelable
import custom.graphics.fonts.extensions.android.os.readEnumByName
import custom.graphics.fonts.extensions.android.os.writeEnumName

/**
 * A [FontUseCase] as [IFontSelectionManager] sends it, with its label as a framework string
 * resource.
 */
class FontUseCaseInfo(
    private val kind: FontUseCase.Kind,
    @param:StringRes private val labelRes: Int,
    private val defaultFamily: String?,
) : Parcelable {
    fun toFontUseCase(resources: Resources): FontUseCase =
        FontUseCase(kind, resources.getText(labelRes), defaultFamily)

    override fun describeContents() = 0

    override fun writeToParcel(dest: Parcel, flags: Int) {
        dest.writeEnumName(kind)
        dest.writeInt(labelRes)
        dest.writeString8(defaultFamily)
    }

    companion object {
        @JvmField
        val CREATOR: Parcelable.Creator<FontUseCaseInfo> =
            object : Parcelable.Creator<FontUseCaseInfo> {
                override fun createFromParcel(source: Parcel) =
                    FontUseCaseInfo(
                        kind = source.readEnumByName(),
                        labelRes = source.readInt(),
                        defaultFamily = source.readString8(),
                    )

                override fun newArray(size: Int) = arrayOfNulls<FontUseCaseInfo>(size)
            }
    }
}
