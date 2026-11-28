/*
 * SPDX-FileCopyrightText: The halogenOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package custom.graphics.fonts

import android.content.res.Resources
import android.os.RemoteException
import android.os.ServiceManager

/**
 * Reads and saves the font selection of the calling user through [IFontSelectionManager]. Every
 * method needs the INSTALL_CUSTOM_FONTS permission.
 */
class FontSelectionManager private constructor(private val service: IFontSelectionManager) {
    /** The use cases of text that a font can be set for, in the order a font picker lists them. */
    fun getFontUseCases(): List<FontUseCase> =
        call { fontUseCases }.map { it.toFontUseCase(Resources.getSystem()) }

    /**
     * The font selection of the calling user as stored, leaving out the font families that are no
     * longer installed.
     */
    fun getFontSelection(): FontSelection = call { fontSelection }

    /**
     * Saves the font selection of the calling user, which the system applies to all text through a
     * font overlay. [FontSelection.EMPTY] brings back the default font of every use case.
     */
    fun setFontSelection(selection: FontSelection): FontSelectionSaveResult = call {
        this.setFontSelection(selection)
    }

    private inline fun <T> call(block: IFontSelectionManager.() -> T): T =
        try {
            service.block()
        } catch (e: RemoteException) {
            throw e.rethrowFromSystemServer()
        }

    companion object {
        /** The client of the service, or `null` on a system that does not run it. */
        @JvmStatic
        fun find(): FontSelectionManager? =
            ServiceManager.checkService(IFontSelectionManager.DESCRIPTOR)?.let {
                FontSelectionManager(IFontSelectionManager.Stub.asInterface(it))
            }
    }
}
