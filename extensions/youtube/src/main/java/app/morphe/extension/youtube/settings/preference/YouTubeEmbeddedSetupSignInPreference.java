/*
 * Copyright 2026 Morphe.
 * https://github.com/r-i-s-u/morphe-patches
 *
 * See the included NOTICE file for GPLv3 Section 7 terms that apply to Morphe contributions.
 */

package app.morphe.extension.youtube.settings.preference;

import android.content.Context;
import android.util.AttributeSet;

import app.morphe.extension.shared.settings.preference.WebsiteSignInPreference;
import app.morphe.extension.shared.spoof.ClientType;

/** Opens Google's EmbeddedSetup sign-in page from YouTube's Add account flow. */
@SuppressWarnings("unused")
public final class YouTubeEmbeddedSetupSignInPreference extends WebsiteSignInPreference {
    private static final String EMBEDDED_SETUP_URL = "https://accounts.google.com/EmbeddedSetup";

    public YouTubeEmbeddedSetupSignInPreference(Context context, AttributeSet attrs, int defStyleAttr, int defStyleRes) {
        super(context, attrs, defStyleAttr, defStyleRes);
    }

    public YouTubeEmbeddedSetupSignInPreference(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
    }

    public YouTubeEmbeddedSetupSignInPreference(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    public YouTubeEmbeddedSetupSignInPreference(Context context) {
        super(context);
    }

    public static void openForAccountAdd(Context context) {
        YouTubeEmbeddedSetupSignInPreference preference = new YouTubeEmbeddedSetupSignInPreference(context);
        preference.closeHostActivityOnDismiss = true;
        preference.showSignInDialog(ClientType.MWEB);
    }

    @Override
    protected boolean isSettingEnabled() {
        return true;
    }

    @Override
    protected ClientType getWebClient() {
        return ClientType.MWEB;
    }

    @Override
    protected String getSignInUrl(ClientType client) {
        return EMBEDDED_SETUP_URL;
    }
}
