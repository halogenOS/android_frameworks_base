/*
 * Copyright (C) 2020-2025 The LineageOS Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.android.systemui.qs.tiles;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Intent;
import android.os.BatteryManager;
import android.os.Handler;
import android.os.Looper;
import android.os.RemoteException;
import android.os.ServiceManager;
import android.os.ServiceSpecificException;
import android.service.quicksettings.Tile;
import android.util.Log;

import androidx.annotation.Nullable;

import com.android.internal.logging.MetricsLogger;
import com.android.internal.logging.nano.MetricsProto.MetricsEvent;
import com.android.systemui.animation.Expandable;
import com.android.systemui.dagger.qualifiers.Background;
import com.android.systemui.dagger.qualifiers.Main;
import com.android.systemui.plugins.ActivityStarter;
import com.android.systemui.plugins.FalsingManager;
import com.android.systemui.plugins.statusbar.StatusBarStateController;
import com.android.systemui.plugins.qs.QSTile.BooleanState;
import com.android.systemui.qs.QSHost;
import com.android.systemui.qs.QsEventLogger;
import com.android.systemui.qs.logging.QSLogger;
import com.android.systemui.qs.tileimpl.QSTileImpl;
import com.android.systemui.res.R;
import com.android.systemui.statusbar.policy.BatteryController;

import vendor.lineage.powershare.IPowerShare;

import javax.inject.Inject;

public class PowerShareTile extends QSTileImpl<BooleanState>
        implements BatteryController.BatteryStateChangeCallback {

    public static final String TILE_SPEC = "powershare";

    private IPowerShare mPowerShare;
    private BatteryController mBatteryController;
    private NotificationManager mNotificationManager;
    private Notification mNotification;
    @Nullable
    private volatile Integer mBatteryLevel;
    @Nullable
    private volatile Integer mMinBatteryLevel;
    private volatile boolean mDestroyed;
    private static final String CHANNEL_ID = TILE_SPEC;
    private static final int NOTIFICATION_ID = 273298;

    @Inject
    public PowerShareTile(
            QSHost host,
            QsEventLogger uiEventLogger,
            @Background Looper backgroundLooper,
            @Main Handler mainHandler,
            FalsingManager falsingManager,
            MetricsLogger metricsLogger,
            StatusBarStateController statusBarStateController,
            ActivityStarter activityStarter,
            QSLogger qsLogger,
            BatteryController batteryController
    ) {
        super(host, uiEventLogger, backgroundLooper, mainHandler, falsingManager, metricsLogger,
                statusBarStateController, activityStarter, qsLogger);
        mPowerShare = getPowerShare();
        if (mPowerShare == null) {
            return;
        }

        mBatteryController = batteryController;
        mNotificationManager = mContext.getSystemService(NotificationManager.class);

        NotificationChannel notificationChannel = new NotificationChannel(CHANNEL_ID,
                mContext.getString(R.string.quick_settings_powershare_label),
                NotificationManager.IMPORTANCE_DEFAULT);
        mNotificationManager.createNotificationChannel(notificationChannel);

        Notification.Builder builder = new Notification.Builder(mContext, CHANNEL_ID);
        builder.setContentTitle(
                mContext.getString(R.string.quick_settings_powershare_enabled_label));
        builder.setSmallIcon(R.drawable.ic_qs_powershare);
        builder.setOnlyAlertOnce(true);
        mNotification = builder.build();
        mNotification.flags |= Notification.FLAG_NO_CLEAR | Notification.FLAG_ONGOING_EVENT;
        mNotification.visibility = Notification.VISIBILITY_PUBLIC;

        batteryController.addCallback(this);
    }

    @Override
    protected void handleDestroy() {
        mDestroyed = true;
        if (mBatteryController != null) {
            mBatteryController.removeCallback(this);
        }
        if (mNotificationManager != null) {
            mNotificationManager.cancel(NOTIFICATION_ID);
        }
        super.handleDestroy();
    }

    @Override
    public void onBatteryLevelChanged(int level, boolean pluggedIn, boolean charging) {
        Integer prevLevel = mBatteryLevel;
        mBatteryLevel = level;
        Integer minBattery = mMinBatteryLevel;
        if (prevLevel == null
                || (minBattery != null && (prevLevel < minBattery) != (level < minBattery))) {
            refreshState();
        }
    }

    @Override
    public void onPowerSaveChanged(boolean isPowerSave) {
        if (isPowerSave) {
            mHandler.post(() -> {
                if (mDestroyed) {
                    return;
                }
                disablePowerShareInPowerSave();
            });
        } else {
            refreshState();
        }
    }

    @Override
    public boolean isAvailable() {
        return mPowerShare != null;
    }

    @Override
    public BooleanState newTileState() {
        BooleanState state = new BooleanState();
        state.handlesLongClick = false;
        return state;
    }

    @Override
    public void handleClick(@Nullable Expandable expandable) {
        try {
            mPowerShare.setEnabled(!mPowerShare.isEnabled());
        } catch (RemoteException | ServiceSpecificException | UnsupportedOperationException ex) {
            Log.e(TAG, "Failed to toggle PowerShare", ex);
        }
        refreshState();
    }

    @Override
    public Intent getLongClickIntent() {
        return null;
    }

    @Override
    public CharSequence getTileLabel() {
        if (mBatteryController.isPowerSave()) {
            return mContext.getString(R.string.quick_settings_powershare_off_powersave_label);
        }
        Integer batteryLevel = mBatteryLevel;
        Integer minBattery = mMinBatteryLevel;
        if (batteryLevel != null && minBattery != null && batteryLevel < minBattery) {
            return mContext.getString(R.string.quick_settings_powershare_off_low_battery_label);
        }

        return mContext.getString(R.string.quick_settings_powershare_label);
    }

    @Override
    protected void handleUpdateState(BooleanState state, Object arg) {
        if (!isAvailable() || mDestroyed) {
            return;
        }

        state.icon = ResourceIcon.get(R.drawable.ic_qs_powershare);
        state.label = mContext.getString(R.string.quick_settings_powershare_label);

        boolean enabled;
        try {
            enabled = mPowerShare.isEnabled();
        } catch (RemoteException | ServiceSpecificException | UnsupportedOperationException ex) {
            Log.e(TAG, "Failed to query PowerShare state", ex);
            mNotificationManager.cancel(NOTIFICATION_ID);
            state.value = false;
            state.state = Tile.STATE_UNAVAILABLE;
            return;
        }

        state.value = enabled;
        if (!mDestroyed) {
            if (enabled) {
                mNotificationManager.notify(NOTIFICATION_ID, mNotification);
            } else {
                mNotificationManager.cancel(NOTIFICATION_ID);
            }
        }

        Integer minBattery = getMinBatteryLevel();
        mMinBatteryLevel = minBattery;
        if (minBattery == null) {
            state.state = Tile.STATE_UNAVAILABLE;
            return;
        }

        Integer batteryLevel = mBatteryLevel;
        int level = batteryLevel != null ? batteryLevel : getBatteryLevel();

        if (mBatteryController.isPowerSave() || level < minBattery) {
            state.state = Tile.STATE_UNAVAILABLE;
        } else if (!state.value) {
            state.state = Tile.STATE_INACTIVE;
        } else {
            state.state = Tile.STATE_ACTIVE;
        }
    }

    @Override
    public int getMetricsCategory() {
        return MetricsEvent.CUSTOM;
    }

    @Override
    public void handleSetListening(boolean listening) {
    }

    private synchronized IPowerShare getPowerShare() {
        final String fqName = IPowerShare.DESCRIPTOR + "/default";

        try {
            return IPowerShare.Stub.asInterface(ServiceManager.getService(fqName));
        } catch (Exception e) {
            // Handle both RemoteException and ServiceNotFoundException
            Log.e(TAG, "Failed to get PowerShare service", e);
            return null;
        }
    }

    private void disablePowerShareInPowerSave() {
        try {
            mPowerShare.setEnabled(false);
        } catch (RemoteException | ServiceSpecificException | UnsupportedOperationException ex) {
            Log.e(TAG, "Failed to disable PowerShare in power save mode", ex);
        }
        refreshState();
    }

    @Nullable
    private Integer getMinBatteryLevel() {
        try {
            return mPowerShare.getMinBattery();
        } catch (RemoteException | ServiceSpecificException | UnsupportedOperationException ex) {
            Log.e(TAG, "Failed to query PowerShare minimum battery level", ex);
            return null;
        }
    }

    private int getBatteryLevel() {
        BatteryManager bm = mContext.getSystemService(BatteryManager.class);
        return bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY);
    }
}
