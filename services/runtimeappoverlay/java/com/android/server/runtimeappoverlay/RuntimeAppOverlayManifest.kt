/*
 * SPDX-FileCopyrightText: The halogenOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.server.runtimeappoverlay

import android.os.Bundle

object RuntimeAppOverlayManifest {
    private const val TARGET_META_DATA = "custom.runtime_app_overlay.target"

    @JvmStatic fun targetOf(metaData: Bundle?): String? = metaData?.getString(TARGET_META_DATA)
}
