/*
 * Copyright 2026 Morphe.
 * https://github.com/MorpheApp/morphe-patches
 *
 * See the included NOTICE file for GPLv3 Section 7 terms that apply to Morphe contributions.
 */

package app.morphe.extension.youtube.settings.preference;

import android.content.Context;
import android.util.AttributeSet;

import app.morphe.extension.shared.settings.preference.WebsiteSignInPreference;
import app.morphe.extension.shared.spoof.ClientType;

/**
 * Web sign-in entry that is available independently of video stream spoofing.
 * This signs in to YouTube's website session, not Android's account manager.
 */
@SuppressWarnings("unused")
public final class YouTubeWebsiteSignInPreference extends WebsiteSignInPreference {
    private static final String EMBEDDED_SETUP_URL = "https://accounts.google.com/EmbeddedSetup";

    public YouTubeWebsiteSignInPreference(Context context, AttributeSet attrs, int defStyleAttr, int defStyleRes) {
        super(context, attrs, defStyleAttr, defStyleRes);
    }

    public YouTubeWebsiteSignInPreference(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
    }

    public YouTubeWebsiteSignInPreference(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    public YouTubeWebsiteSignInPreference(Context context) {
        super(context);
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

    public static void openForAccountAdd(Context context) {
        YouTubeWebsiteSignInPreference preference = new YouTubeWebsiteSignInPreference(context);
        preference.closeHostActivityOnDismiss = true;
        preference.showSignInDirectly();
    }

    private void showSignInDirectly() {
        showSignInDialog(getWebClient());
    }

}
