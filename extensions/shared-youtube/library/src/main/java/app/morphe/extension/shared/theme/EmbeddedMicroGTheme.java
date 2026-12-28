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
import android.webkit.CookieManager;
import android.webkit.WebView;

/**
 * Gives the embedded MicroG activities the active Morphe theme resource configuration.
 */
public final class EmbeddedMicroGTheme {
    private static final Object WEBVIEW_INIT_LOCK = new Object();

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
     * Initializes and caches the WebView provider on the main thread while the host theme
     * resource loaders are detached. Must be called before account removal so YouTube's
     * background cookie cleanup (which calls CookieManager.getInstance() directly) cannot be
     * the first provider initialization and leave Chromium's SafeMode state half-registered.
     */
    public static void prewarmWebViewProvider(Context base) {
        if (base == null) return;
        Context app = base.getApplicationContext();
        if (app == null) app = base;

        synchronized (WEBVIEW_INIT_LOCK) {
            boolean dark = ThemeColorPatch.isDarkTheme();
            ThemeColorOverlay.removeFrom(app);
            try {
                CookieManager.getInstance();
            } finally {
                ThemeColorOverlay.applyTo(app, dark);
            }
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
    public static WebView createWebView(Context base) {
        if (base == null) throw new IllegalArgumentException("WebView context is null");
        Context app = base.getApplicationContext();
        if (app == null) app = base;

        synchronized (WEBVIEW_INIT_LOCK) {
            boolean dark = ThemeColorPatch.isDarkTheme();
            // WebView's provider initializes against ActivityThread's Application context, not
            // merely the context passed to its constructor. Temporarily remove the app's custom
            // ResourcesLoader while Chromium initializes, then immediately restore the active
            // Morphe theme before the UI can draw.
            ThemeColorOverlay.removeFrom(app);
            try {
                Configuration configuration = new Configuration(app.getResources().getConfiguration());
                Configuration deviceConfiguration = Resources.getSystem().getConfiguration();
                configuration.mcc = deviceConfiguration.mcc;
                configuration.mnc = deviceConfiguration.mnc;
                Context webViewContext = app.createConfigurationContext(configuration);
                ThemeColorOverlay.removeFrom(webViewContext);
                return new WebView(webViewContext);
            } finally {
                ThemeColorOverlay.applyTo(app, dark);
            }
        }
    }
}
