/*
 * SPDX-FileCopyrightText: The halogenOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package custom.graphics.fonts.extensions.android.os

import android.os.BadParcelableException
import android.os.Parcel

/** Writes [value] by its name, which stays when constants are added or reordered. */
internal fun Parcel.writeEnumName(value: Enum<*>) = writeString8(value.name)

/** Reads a constant written by [writeEnumName], failing on a name that no constant of [T] has. */
internal inline fun <reified T : Enum<T>> Parcel.readEnumByName(): T {
    val name = readString8()
    return enumValues<T>().firstOrNull { it.name == name }
        ?: throw BadParcelableException("No ${T::class.java.simpleName} is named $name")
}
