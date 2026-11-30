/*
 * Experimental: built-in GmsCore for YouTube. See BuiltInGmsCorePatch.kt.
 */

package app.morphe.extension.shared.gms;

import android.app.Service;
import android.content.Intent;
import android.os.Bundle;
import android.os.IBinder;

import androidx.annotation.Nullable;

import app.morphe.extension.shared.Logger;

/**
 * Receives the GCM/FCM register and unregister intents that the app would normally send to GmsCore.
 * The service is declared in the manifest by the "Built-in GmsCore" patch.
 * <p>
 * Phase 1: only logs the received action and extra keys, to verify the redirect works.
 * Checkin, the MCS connection and the registration reply are not implemented yet.
 */
@SuppressWarnings("unused")
public class BuiltInGcmService extends Service {

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(@Nullable Intent intent, int flags, int startId) {
        try {
            if (intent != null) {
                final String action = intent.getAction();
                final Bundle extras = intent.getExtras();
                Logger.printInfo(() -> "Built-in GmsCore received: " + action
                        + " extras: " + (extras == null ? "none" : extras.keySet()));
            }
        } catch (Exception ex) {
            Logger.printException(() -> "onStartCommand failure", ex);
        }

        stopSelf(startId);
        return START_NOT_STICKY;
    }
}
