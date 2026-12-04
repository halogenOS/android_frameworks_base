/*
 * SPDX-FileCopyrightText: The halogenOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.server.graphics.fonts;

import android.annotation.NonNull;
import android.app.ActivityManagerInternal;
import android.content.ContentResolver;
import android.content.om.FabricatedOverlay;
import android.content.om.OverlayIdentifier;
import android.content.om.OverlayManagerTransaction;
import android.content.pm.UserInfo;
import android.content.res.Resources;
import android.database.ContentObserver;
import android.net.Uri;
import android.os.Handler;
import android.os.UserHandle;
import android.util.Slog;
import android.util.TypedValue;

import com.android.internal.util.Preconditions;
import com.android.server.fontselection.EarlierReleaseFontChoices;
import com.android.server.fontselection.FontUseCaseResources;
import com.android.server.fontselection.StoredFontSelection;
import com.android.server.om.OverlayManagerInternal;
import com.android.server.pm.UserManagerInternal;

import java.util.Collection;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.function.IntConsumer;
import java.util.function.IntFunction;
import java.util.function.Predicate;
import java.util.function.Supplier;

import custom.graphics.fonts.FontSelection;
import custom.graphics.fonts.FontUseCase;

/**
 * Builds the font overlay for each user from the user's font selection and the default font
 * family of each use case, through {@link FontUseCaseResources#resolveOverlayFamilies}.
 *
 * <p>Every overlay build runs on one handler, so builds commit in the order they were requested.
 */
final class UserFontOverlays {
    private static final String TAG = "UserFontOverlays";

    private static final String CUSTOM_FONT_OVERLAY_PACKAGE = "android";
    private static final String CUSTOM_FONT_OVERLAY_NAME_PREFIX = "custom_font_family_u";
    /**
     * The overlays of the release before the font selection. That release named them
     * {@link #CUSTOM_FONT_OVERLAY_NAME_PREFIX} first, which every rebuild here replaces.
     */
    private static final String EARLIER_RELEASE_OVERLAY_NAME_PREFIX = "font_family_u";

    @NonNull
    private final ContentResolver mContentResolver;
    @NonNull
    private final Resources mResources;
    @NonNull
    private final StoredFontSelection mStoredFontSelection;
    @NonNull
    private final Handler mHandler;
    @NonNull
    private final OverlayManagerInternal mOverlayManager;
    @NonNull
    private final ActivityManagerInternal mActivityManager;
    @NonNull
    private final UserManagerInternal mUserManager;
    @NonNull
    private final IntFunction<FontSelection> mReadSelection;
    @NonNull
    private final Supplier<Map<FontUseCase.Kind, String>> mDefaultFamilies;

    UserFontOverlays(@NonNull ContentResolver contentResolver, @NonNull Resources resources,
            @NonNull StoredFontSelection storedFontSelection, @NonNull Handler handler,
            @NonNull OverlayManagerInternal overlayManager,
            @NonNull ActivityManagerInternal activityManager,
            @NonNull UserManagerInternal userManager,
            @NonNull IntFunction<FontSelection> readSelection,
            @NonNull Supplier<Map<FontUseCase.Kind, String>> defaultFamilies) {
        mContentResolver = contentResolver;
        mResources = resources;
        mStoredFontSelection = storedFontSelection;
        mHandler = handler;
        mOverlayManager = Objects.requireNonNull(overlayManager);
        mActivityManager = Objects.requireNonNull(activityManager);
        mUserManager = Objects.requireNonNull(userManager);
        mReadSelection = readSelection;
        mDefaultFamilies = defaultFamilies;
    }

    /**
     * Rebuilds the overlay of a user on every change to the selection, moves the setting of earlier
     * builds into the selection whenever a restore writes it, and removes the overlay with the
     * user.
     */
    void start() {
        observe(StoredFontSelection.SELECTION_URI, this::applyFont);
        observe(StoredFontSelection.SINGLE_FONT_URI, this::moveSingleFontSetting);
        mUserManager.addUserLifecycleListener(new UserManagerInternal.UserLifecycleListener() {
            @Override
            public void onUserRemoved(UserInfo user) {
                post(() -> commitFontOverlay(Map.of(), user.id));
            }
        });
    }

    /** Builds the overlay of a user that starts. */
    void applyFontForUser(int userId) {
        post(() -> moveSingleFontSettingAndApplyFont(userId));
    }

    /**
     * Moves the font choices of the release before the font selection into it and removes the
     * overlays of that release, then runs {@code deleteChoices} unless a choice failed to move. A
     * moved choice rebuilds the overlay through the observer of the selection.
     */
    void moveEarlierReleaseChoices(@NonNull EarlierReleaseFontChoices choices,
            @NonNull Predicate<String> isInstalled,
            @NonNull Function<String, String> replacementOf, @NonNull Runnable deleteChoices) {
        post(() -> {
            if (choices.moveInto(mStoredFontSelection, mUserManager.getUserIds(), isInstalled,
                    replacementOf, this::removeEarlierReleaseOverlay)) {
                deleteChoices.run();
            }
        });
    }

    /** Builds the overlay of every started user, after the installed font families changed. */
    void applyFontForStartedUsers() {
        post(() -> {
            for (int userId : mActivityManager.getStartedUserIds()) {
                applyFont(userId);
            }
        });
    }

    private void observe(@NonNull Uri uri, @NonNull IntConsumer handleChange) {
        mContentResolver.registerContentObserver(uri, false /* notifyForDescendants */,
                new ContentObserver(mHandler) {
                    @Override
                    public void onChange(boolean selfChange, @NonNull Collection<Uri> uris,
                            int flags, int userId) {
                        handleChange.accept(userId);
                    }
                },
                UserHandle.USER_ALL);
    }

    private void post(@NonNull Runnable updateOverlays) {
        if (!mHandler.post(updateOverlays)) {
            Slog.e(TAG, "Leaving the font overlays as they are, as the thread that builds them"
                    + " has quit");
        }
    }

    /**
     * Moves the setting of earlier builds into the selection. Its write rebuilds the overlay
     * through the observer of the selection.
     */
    private void moveSingleFontSetting(int userId) {
        Preconditions.checkState(mHandler.getLooper().isCurrentThread());
        mStoredFontSelection.moveSingleFontSetting(userId);
    }

    private void moveSingleFontSettingAndApplyFont(int userId) {
        moveSingleFontSetting(userId);
        applyFont(userId);
    }

    private void applyFont(int userId) {
        commitFontOverlay(FontUseCaseResources.resolveOverlayFamilies(
                mResources, mReadSelection.apply(userId), mDefaultFamilies.get()), userId);
    }

    /**
     * Sets each resource of {@code familyByResource} to its font family through a fabricated
     * overlay, or removes the overlay when there is none.
     */
    private void commitFontOverlay(@NonNull Map<String, String> familyByResource, int userId) {
        Preconditions.checkState(mHandler.getLooper().isCurrentThread());
        // One fabricated overlay per user — name embeds the user id so overlays do not collide.
        final String overlayName = CUSTOM_FONT_OVERLAY_NAME_PREFIX + userId;
        final OverlayIdentifier id = new OverlayIdentifier(
                CUSTOM_FONT_OVERLAY_PACKAGE, overlayName);

        if (familyByResource.isEmpty()) {
            commit(new OverlayManagerTransaction.Builder()
                    .unregisterFabricatedOverlay(id)
                    .build(), userId);
            return;
        }

        final FabricatedOverlay overlay = new FabricatedOverlay(
                overlayName, CUSTOM_FONT_OVERLAY_PACKAGE);
        overlay.setOwningPackage(CUSTOM_FONT_OVERLAY_PACKAGE);
        familyByResource.forEach((resName, familyName) -> overlay.setResourceValue(
                resName, TypedValue.TYPE_STRING, familyName, null /* configuration */));
        commit(new OverlayManagerTransaction.Builder()
                .registerFabricatedOverlay(overlay)
                .setEnabled(id, true, userId)
                .build(), userId);
    }

    private void removeEarlierReleaseOverlay(int userId) {
        Preconditions.checkState(mHandler.getLooper().isCurrentThread());
        commit(new OverlayManagerTransaction.Builder()
                .unregisterFabricatedOverlay(new OverlayIdentifier(CUSTOM_FONT_OVERLAY_PACKAGE,
                        EARLIER_RELEASE_OVERLAY_NAME_PREFIX + userId))
                .build(), userId);
    }

    private void commit(@NonNull OverlayManagerTransaction transaction, int userId) {
        try {
            mOverlayManager.commit(transaction);
        } catch (SecurityException e) {
            // OverlayManagerService reports a refused transaction as SecurityException.
            Slog.wtf(TAG, "Overlay manager refused the font overlay for user " + userId, e);
        }
    }
}
