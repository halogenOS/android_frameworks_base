/*
 * SPDX-FileCopyrightText: The halogenOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.server.fontselection

import android.content.res.Resources
import custom.graphics.fonts.FontSelection
import custom.graphics.fonts.FontUseCase.Kind
import custom.graphics.fonts.FontUseCaseInfo

/**
 * The resources of `android` that belong to one [Kind]: its label, the config string naming the
 * font package it draws in by default, and the strings that the font overlay sets to its font.
 */
class FontUseCaseResources
internal constructor(
    private val labelRes: Int,
    private val defaultFamilyRes: Int,
    private val overlayResources: List<Int>,
) {
    companion object {
        private val byKind: Map<Kind, FontUseCaseResources> =
            Kind.entries.associateWith(::fontUseCaseResourcesOf)

        /**
         * The use cases as the font service sends them, in the order of [Kind.pickerRank], each
         * drawing in its [defaultFamilies].
         */
        @JvmStatic
        fun listFontUseCaseInfos(defaultFamilies: Map<Kind, String>): List<FontUseCaseInfo> =
            byKind.entries
                .sortedBy { (kind, _) -> kind.pickerRank }
                .map { (kind, useCase) ->
                    FontUseCaseInfo(kind, useCase.labelRes, defaultFamilies[kind])
                }

        /** The font package of each use case that configures a default one. */
        @JvmStatic
        fun readConfiguredDefaultFamilies(resources: Resources): Map<Kind, String> =
            byKind
                .mapNotNull { (kind, useCase) ->
                    resources
                        .getString(useCase.defaultFamilyRes)
                        .ifEmpty { null }
                        ?.let { kind to it }
                }
                .toMap()

        /**
         * The font family of each overlay resource, by resource name: the family [selection] gives
         * its use case, with the default font of each use case in [defaultFamilies]. The resources
         * of use cases that draw in the stock font are left out.
         */
        @JvmStatic
        fun resolveOverlayFamilies(
            resources: Resources,
            selection: FontSelection,
            defaultFamilies: Map<Kind, String>,
        ): Map<String, String> =
            byKind
                .flatMap { (kind, useCase) ->
                    selection
                        .getFamilyFor(kind, defaultFamilies::get)
                        ?.let { family ->
                            useCase.overlayResources.map { resources.getResourceName(it) to family }
                        }
                        .orEmpty()
                }
                .toMap()
    }
}
