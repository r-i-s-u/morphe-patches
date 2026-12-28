/*
 * Copyright 2026 Morphe.
 * https://github.com/MorpheApp/morphe-patches
 *
 * See the included NOTICE file for GPLv3 Section 7 terms that apply to code in this file.
 */

package app.morphe.extension.shared.theme;

import android.content.Context;
import android.content.res.Configuration;
import android.content.res.Resources;

/**
 * Gives the embedded MicroG activities the active Morphe theme resource configuration.
 */
public final class EmbeddedMicroGTheme {
    private EmbeddedMicroGTheme() {}

    public static Context wrapContext(Context base) {
        if (base == null || !ThemeColorPatch.isPatchIncluded()) return base;

        try {
            // MicroG's DayNight theme uses uiMode, while Morphe's Theme patch selects its
            // background with MCC/MNC resource variants. Keep the two selectors in sync.
            Configuration configuration = new Configuration(base.getResources().getConfiguration());
            int nightMask = Configuration.UI_MODE_NIGHT_MASK;
            int nightMode = ThemeColorPatch.isDarkTheme()
                    ? Configuration.UI_MODE_NIGHT_YES
                    : Configuration.UI_MODE_NIGHT_NO;
            configuration.uiMode = (configuration.uiMode & ~nightMask) | nightMode;
            Context themed = base.createConfigurationContext(configuration);
            Context wrapped = ThemeColorPatch.wrapContext(themed);
            return wrapped == null ? themed : wrapped;
        } catch (Throwable ignored) {
            return base;
        }
    }

    /**
     * Creates a WebView context without Morphe's host-only resource variants/loaders.
     *
     * Android's WebView provider initializes in a non-host resource environment. Passing the
     * host's theme resource overlay through that boundary can make Chromium register its process
     * actions twice and fail provider startup. Keep the app identity and other configuration, but
     * restore the device MCC/MNC and remove Morphe's custom-color loader from this child context.
     */
    public static Context wrapWebViewContext(Context base) {
        if (base == null) return null;
        try {
            Configuration configuration =
                    new Configuration(base.getResources().getConfiguration());
            Configuration deviceConfiguration = Resources.getSystem().getConfiguration();
            configuration.mcc = deviceConfiguration.mcc;
            configuration.mnc = deviceConfiguration.mnc;
            Context webViewContext = base.createConfigurationContext(configuration);
            ThemeColorOverlay.removeFrom(webViewContext);
            return webViewContext;
        } catch (Throwable ignored) {
            return base;
        }
    }
}
