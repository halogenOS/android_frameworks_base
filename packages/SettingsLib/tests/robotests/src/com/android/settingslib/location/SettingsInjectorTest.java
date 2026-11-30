/*
 * SPDX-FileCopyrightText: The halogenOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.settingslib.location;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import android.app.ActivityManager;
import android.content.Context;
import android.content.Intent;
import android.os.PowerExemptionManager;
import android.os.UserHandle;

import androidx.preference.Preference;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.robolectric.RobolectricTestRunner;

@RunWith(RobolectricTestRunner.class)
public final class SettingsInjectorTest {

    private static final String PACKAGE_NAME = "com.example.location";
    private static final UserHandle PROFILE = UserHandle.of(10);

    @Mock
    private Context mContext;
    @Mock
    private Context mProfileContext;
    @Mock
    private ActivityManager mActivityManager;
    @Mock
    private PowerExemptionManager mPowerExemptionManager;
    @Mock
    private Preference mPreference;

    private SettingsInjector.Setting mSetting;

    @Before
    public void setUp() {
        MockitoAnnotations.initMocks(this);
        when(mContext.getSystemService(Context.ACTIVITY_SERVICE)).thenReturn(mActivityManager);
        when(mContext.createContextAsUser(PROFILE, 0)).thenReturn(mProfileContext);
        when(mProfileContext.getSystemService(PowerExemptionManager.class))
                .thenReturn(mPowerExemptionManager);

        final InjectedSetting injectedSetting = new InjectedSetting.Builder()
                .setPackageName(PACKAGE_NAME)
                .setClassName(PACKAGE_NAME + ".StatusService")
                .setTitle("Location services")
                .setSettingsActivity(PACKAGE_NAME + ".SettingsActivity")
                .setUserHandle(PROFILE)
                .build();
        mSetting = new SettingsInjector(mContext).new Setting(injectedSetting, mPreference);
    }

    /**
     * An idle app is refused background service starts unless it is on the temporary allowlist,
     * so the app of the setting's user is placed there before its service is started.
     */
    @Test
    public void startService_allowsAppOfSettingUserBeforeStartingService() {
        when(mActivityManager.isUserRunning(PROFILE.getIdentifier())).thenReturn(true);

        mSetting.startService();

        final InOrder inOrder = inOrder(mPowerExemptionManager, mContext);
        inOrder.verify(mPowerExemptionManager).addToTemporaryAllowList(eq(PACKAGE_NAME),
                anyInt(), anyString(), anyLong());
        inOrder.verify(mContext).startServiceAsUser(any(Intent.class), eq(PROFILE));
    }

    @Test
    public void startService_userNotRunning_allowsNothing() {
        when(mActivityManager.isUserRunning(PROFILE.getIdentifier())).thenReturn(false);

        mSetting.startService();

        verify(mPowerExemptionManager, never()).addToTemporaryAllowList(
                anyString(), anyInt(), anyString(), anyLong());
        verify(mContext, never()).startServiceAsUser(any(Intent.class), any(UserHandle.class));
    }
}
