/*
 * SPDX-FileCopyrightText: The halogenOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

@file:JvmName("FontConfigs")

package com.android.server.fontstores

import android.os.LocaleList
import android.text.FontConfig

/**
 * Returns this config with [families] added. A family of [families] replaces the family of this
 * config that has the same name.
 */
fun FontConfig.withNamedFamilies(families: List<FontConfig.NamedFamilyList>): FontConfig {
    val names = families.mapTo(HashSet()) { it.name }
    return FontConfig(
        fontFamilies,
        aliases,
        namedFamilyLists.filterNot { it.name in names } + families,
        localeFallbackCustomizations,
        lastModifiedTimeMillis,
        configVersion,
    )
}

/** The font family [name] made of [fonts], found by every app by that name. */
fun namedFamilyListOf(name: String, fonts: List<FontConfig.Font>): FontConfig.NamedFamilyList =
    FontConfig.NamedFamilyList(
        listOf(
            FontConfig.FontFamily(
                fonts,
                LocaleList.getEmptyLocaleList(),
                FontConfig.FontFamily.VARIANT_DEFAULT,
            )
        ),
        name,
        null, // fallback
    )

/** The names by which apps find the families of this config: named families and aliases. */
internal val FontConfig.familyNames: Set<String>
    get() = namedFamilyLists.mapTo(HashSet()) { it.name } + aliases.map { it.name }
