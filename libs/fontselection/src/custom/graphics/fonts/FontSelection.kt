/*
 * SPDX-FileCopyrightText: The halogenOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package custom.graphics.fonts

import android.os.BadParcelableException
import android.os.Parcel
import android.os.Parcelable
import custom.graphics.fonts.FontUseCase.Kind
import custom.graphics.fonts.extensions.android.os.readEnumByName
import custom.graphics.fonts.extensions.android.os.writeEnumName
import java.util.Collections
import java.util.EnumMap
import java.util.Objects
import java.util.function.Function
import java.util.function.Predicate

/**
 * The fonts a user selected: one font family for all text, or a font family for each of some
 * [Kind]s. A use case without a selected font draws in the font [getFamilyFor] gives it.
 *
 * @property allTextFamily the font family of all text, `null` when none is selected for all text
 * @property useCaseFamilies the font family of each use case, empty when one font is selected for
 *   all text
 * @see FontSelectionManager.setFontSelection
 */
class FontSelection
private constructor(val allTextFamily: String?, val useCaseFamilies: Map<Kind, String>) :
    Parcelable {

    val families: Set<String>
        get() = allTextFamily?.let { setOf(it) } ?: useCaseFamilies.values.toSet()

    val isEmpty: Boolean
        get() = allTextFamily == null && useCaseFamilies.isEmpty()

    /**
     * The font the use case [kind] draws in: its own pick, else the all-text pick, else
     * [defaultFamilyOf] for [kind], else, for every kind but body text, the font of body text.
     * `null`: the stock font.
     */
    fun getFamilyFor(kind: Kind, defaultFamilyOf: Function<Kind, String?>): String? =
        getPickedFamily(kind)
            ?: defaultFamilyOf.apply(kind)
            ?: if (kind == Kind.BODY) null else getFamilyFor(Kind.BODY, defaultFamilyOf)

    /**
     * This selection without the fonts [isRemoved] accepts: an all-text pick of such a font becomes
     * [EMPTY].
     */
    fun withoutFamilies(isRemoved: Predicate<String>): FontSelection =
        when {
            allTextFamily == null ->
                forUseCases(useCaseFamilies.filterValues { !isRemoved.test(it) })
            isRemoved.test(allTextFamily) -> EMPTY
            else -> this
        }

    /** The font this selection picks for each kind it picks one for. */
    fun toUseCaseFamilies(): Map<Kind, String> =
        Kind.entries
            .mapNotNull { kind -> getPickedFamily(kind)?.let { kind to it } }
            .toMap(EnumMap(Kind::class.java))

    private fun getPickedFamily(kind: Kind): String? = allTextFamily ?: useCaseFamilies[kind]

    override fun equals(other: Any?): Boolean =
        other is FontSelection &&
            allTextFamily == other.allTextFamily &&
            useCaseFamilies == other.useCaseFamilies

    override fun hashCode(): Int = Objects.hash(allTextFamily, useCaseFamilies)

    override fun describeContents() = 0

    override fun writeToParcel(dest: Parcel, flags: Int) {
        dest.writeString8(allTextFamily)
        dest.writeInt(useCaseFamilies.size)
        useCaseFamilies.forEach { (kind, family) ->
            dest.writeEnumName(kind)
            dest.writeString8(family)
        }
    }

    companion object {
        @JvmField val EMPTY = FontSelection(allTextFamily = null, useCaseFamilies = emptyMap())

        @JvmStatic
        fun forAllText(family: String) =
            FontSelection(allTextFamily = family, useCaseFamilies = emptyMap())

        @JvmStatic
        fun forUseCases(families: Map<Kind, String>) =
            FontSelection(
                allTextFamily = null,
                useCaseFamilies =
                    Collections.unmodifiableMap(
                        EnumMap<Kind, String>(Kind::class.java).apply { putAll(families) }
                    ),
            )

        /**
         * The font picked in each row of a per use case list: every kind the same font gives
         * [forAllText], no kind gives [EMPTY].
         */
        @JvmStatic
        fun fromRows(families: Map<Kind, String>): FontSelection {
            val distinctFamilies = families.values.toSet()
            return if (distinctFamilies.size == 1 && families.keys.containsAll(Kind.entries)) {
                forAllText(distinctFamilies.single())
            } else {
                forUseCases(families)
            }
        }

        @JvmField
        val CREATOR: Parcelable.Creator<FontSelection> =
            object : Parcelable.Creator<FontSelection> {
                override fun createFromParcel(source: Parcel): FontSelection {
                    val allTextFamily = source.readString8()
                    val useCaseFamilies = EnumMap<Kind, String>(Kind::class.java)
                    repeat(source.readInt()) {
                        val kind = source.readEnumByName<Kind>()
                        val family =
                            source.readString8()
                                ?: throw BadParcelableException("No font family for $kind")
                        if (useCaseFamilies.put(kind, family) != null) {
                            throw BadParcelableException("Two font families for $kind")
                        }
                    }
                    return allTextFamily?.let { forAllText(it) } ?: forUseCases(useCaseFamilies)
                }

                override fun newArray(size: Int) = arrayOfNulls<FontSelection>(size)
            }
    }
}
