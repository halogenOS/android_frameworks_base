/*
 * SPDX-FileCopyrightText: The halogenOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.server.runtimeappoverlay

import android.content.pm.SharedLibraryInfo

data class RuntimeAppOverlayTarget(val packageName: String, val isPreinstalled: Boolean)

data class RuntimeAppOverlayCandidate(
    val packageName: String,
    val isPreinstalled: Boolean,
    val hasSameSignerAsTarget: Boolean,
    val usesLibraryOfTarget: Boolean,
    val ownLibraries: List<SharedLibraryInfo>,
)

enum class AttachRefusal(val reason: String) {
    OVERLAY_NOT_PREINSTALLED("the RAO is not preinstalled"),
    OVERLAY_TARGETS_ITSELF("the RAO names itself as target"),
    SIGNER_DIFFERS_FROM_PREINSTALLED_TARGET("signer differs from preinstalled target"),
    OVERLAY_USES_LIBRARY_OF_TARGET("the RAO uses a library its target declares"),
    OVERLAY_HAS_NO_OWN_LIBRARY("the RAO has no library registered under its own package"),
}

data class RefusedOverlay(val overlayPackageName: String, val refusal: AttachRefusal)

object OverlayAttachment {
    @JvmStatic
    fun librariesToAttach(
        target: RuntimeAppOverlayTarget,
        candidates: Collection<RuntimeAppOverlayCandidate>,
    ): List<SharedLibraryInfo> =
        candidates.filter { it.refusalToAttachTo(target) == null }.flatMap { it.ownLibraries }

    @JvmStatic
    fun refusals(
        target: RuntimeAppOverlayTarget,
        candidates: Collection<RuntimeAppOverlayCandidate>,
    ): List<RefusedOverlay> = candidates.mapNotNull { candidate ->
        candidate.refusalToAttachTo(target)?.let { RefusedOverlay(candidate.packageName, it) }
    }
}

private fun RuntimeAppOverlayCandidate.refusalToAttachTo(
    target: RuntimeAppOverlayTarget
): AttachRefusal? =
    when {
        !isPreinstalled -> AttachRefusal.OVERLAY_NOT_PREINSTALLED
        packageName == target.packageName -> AttachRefusal.OVERLAY_TARGETS_ITSELF
        target.isPreinstalled && !hasSameSignerAsTarget ->
            AttachRefusal.SIGNER_DIFFERS_FROM_PREINSTALLED_TARGET
        usesLibraryOfTarget -> AttachRefusal.OVERLAY_USES_LIBRARY_OF_TARGET
        ownLibraries.isEmpty() -> AttachRefusal.OVERLAY_HAS_NO_OWN_LIBRARY
        else -> null
    }
