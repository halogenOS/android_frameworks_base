/*
 * SPDX-FileCopyrightText: The halogenOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package custom.health.charging.connected;

import android.annotation.Nullable;
import android.os.RemoteException;
import android.os.ServiceManager;
import android.util.Slog;

import custom.health.charging.ChargeLimitState;
import custom.health.charging.IChargeLimitStateCollector;
import custom.health.charging.IChargingControlManager;

import java.util.concurrent.Executor;
import java.util.function.Consumer;

/** Collects the charge limit state that the charging control service publishes. */
public final class ChargeLimitStateReader {
    private static final String TAG = "ChargeLimitStateReader";

    private ChargeLimitStateReader() {}

    /**
     * Calls {@code listener} on {@code executor} with the current charge limit state, then with
     * each change. A null state means it is unknown. Without a published charging control
     * service, {@code listener} is never called.
     */
    public static void collect(Executor executor, Consumer<ChargeLimitState> listener) {
        final IChargingControlManager manager = IChargingControlManager.Stub.asInterface(
                ServiceManager.checkService(IChargingControlManager.DESCRIPTOR));
        if (manager == null) {
            Slog.i(TAG, "No charging control service, reading no charge limit state");
            return;
        }
        try {
            manager.getLimitStateFlow().collect(new IChargeLimitStateCollector.Stub() {
                @Override
                public void emit(@Nullable ChargeLimitState state) {
                    executor.execute(() -> listener.accept(state));
                }
            });
        } catch (RemoteException e) {
            Slog.w(TAG, "Could not collect the charge limit state", e);
        }
    }
}
