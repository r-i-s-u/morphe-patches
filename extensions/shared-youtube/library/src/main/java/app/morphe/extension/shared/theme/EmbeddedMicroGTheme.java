/*
 * Copyright 2026 Morphe.
 * https://github.com/MorpheApp/morphe-patches
 *
 * See the included NOTICE file for GPLv3 Section 7 terms that apply to code in this file.
 */

package app.morphe.extension.shared.theme;

import android.content.Context;
import android.content.res.Configuration;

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
}
