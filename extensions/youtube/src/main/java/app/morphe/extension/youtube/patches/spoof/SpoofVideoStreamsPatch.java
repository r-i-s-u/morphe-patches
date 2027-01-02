/*
 * Copyright 2026 Morphe.
 * https://github.com/MorpheApp/morphe-patches
 *
 * Original hard forked code:
 * https://github.com/ReVanced/revanced-patches/commit/724e6d61b2ecd868c1a9a37d465a688e83a74799
 *
 * See the included NOTICE file for GPLv3 Section 7 terms that apply to Morphe contributions.
 */

package app.morphe.extension.youtube.patches.spoof;

import androidx.annotation.Nullable;

import com.google.protobuf.MessageLite;

import java.util.List;

import app.morphe.extension.shared.settings.Setting;
import app.morphe.extension.shared.spoof.ClientType;
import app.morphe.extension.youtube.settings.Settings;

@SuppressWarnings("unused")
public class SpoofVideoStreamsPatch {

    public static final class SpoofClientAv1Availability implements Setting.Availability {
        @Override
        public boolean isAvailable() {
            ClientType client = Settings.SPOOF_VIDEO_STREAMS_CLIENT_TYPE.get();
            return Settings.SPOOF_VIDEO_STREAMS_CLIENT_TYPE.isAvailable()
                    && (client == ClientType.ANDROID_VR_DASH || client == ClientType.ANDROID_VR_SABR
                    || client == ClientType.ANDROID_VR_EXPERIMENTAL);
        }

        @Override
        public List<Setting<?>> getParentSettings() {
            return List.of(Settings.SPOOF_VIDEO_STREAMS_CLIENT_TYPE);
        }
    }

    /**
     * Injection point.
     */
    public static void setClientOrderToUse() {
        ClientType client = Settings.SPOOF_VIDEO_STREAMS_CLIENT_TYPE.get();

        // Use the Android XR client that has AV1 if user settings allow it.
        if (Settings.SPOOF_VIDEO_STREAMS_AV1.get()) {
            if (client == ClientType.ANDROID_VR_DASH) {
                client = ClientType.ANDROID_XR_DASH;
            } else if (client == ClientType.ANDROID_VR_SABR) {
                client = ClientType.ANDROID_XR_SABR;
            } else if (client == ClientType.ANDROID_VR_EXPERIMENTAL) {
                client = ClientType.ANDROID_XR_EXPERIMENTAL;
            }
        }

        List<ClientType> availableClients = List.of(
                ClientType.TV_SABR,
                ClientType.ANDROID_CREATOR
                // If not signed in to Android VR, there may be playback issues.
                // Only use it if the user has selected it.
                // ClientType.ANDROID_VR_DASH
        );

        app.morphe.extension.shared.spoof.SpoofVideoStreamsPatch.setClientsToUse(
                availableClients, client);
    }

    // The official dev.9 bytecode calls these methods on this extension class. The fork keeps the
    // older, smaller YouTube-specific class because the rest of SVS is owned by the official patch.
    // Keep binary-compatible no-op overrides here so the merged extension cannot fail verification.
    // The shared stream-spoofing and MicroG behavior remains in the shared extension class.

    /** Injection point used by official SVS. */
    public static boolean useSoftwareAv1(boolean original) {
        return original;
    }

    /** Injection point used by official SVS. */
    public static int getSoftwareAv1MaxSize(int original) {
        return original;
    }

    /** Injection point used by official SVS. */
    public static int getSoftwareAv1MaxFrameRate(int original) {
        return original;
    }

    /** Injection point used by official SVS. Returning null keeps the original capabilities. */
    @Nullable
    public static byte[] overrideMediaCapabilities(@Nullable MessageLite mediaCapabilities) {
        return null;
    }
}
