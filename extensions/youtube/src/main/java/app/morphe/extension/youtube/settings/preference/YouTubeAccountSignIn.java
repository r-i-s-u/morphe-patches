/*
 * Copyright 2026 Morphe.
 * https://github.com/MorpheApp/morphe-patches
 *
 * See the included NOTICE file for GPLv3 Section 7 terms that apply to Morphe contributions.
 */

package app.morphe.extension.youtube.settings.preference;

import static app.morphe.extension.shared.StringRef.str;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;

import android.accounts.Account;
import android.accounts.AccountManager;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import androidx.annotation.Nullable;

import org.json.JSONArray;

import java.util.Locale;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.patches.RisuMicroGSupportPatch;
import app.morphe.extension.shared.settings.preference.MicroGSettingsBridge;
import app.morphe.extension.shared.theme.ThemeColorPatch;

/**
 * In-app Google web sign-in for the YouTube account, like the official iOS app.
 * <p>
 * YouTube's Add account flow normally opens the Android add-account screen, and MicroG then opens its
 * own activity with the Google sign-in page in a separate task. That activity shows MicroG's branding,
 * which is not the in-app web sign-in of the iOS app.
 * <p>
 * This opens the same Google EmbeddedSetup page that MicroG uses, in a WebView of this app, and then
 * hands the OAuth token of the signed-in account to MicroG. MicroG exchanges the token for the account
 * master token and creates the Android account that YouTube uses, without showing its own sign-in page.
 */
@SuppressWarnings("unused")
public final class YouTubeAccountSignIn {

    /**
     * The embedded sign-in page of Google, which is made for the Android account flow.
     */
    private static final String EMBEDDED_SETUP_URL = "https://accounts.google.com/EmbeddedSetup";

    /**
     * Pages that mean the sign-in has finished. They are the same pages MicroG waits for.
     */
    private static final String GOOGLE_SUITE_URL = "https://accounts.google.com/signin/continue";
    private static final String PROGRAMMATIC_AUTH_URL = "https://accounts.google.com/o/oauth2/programmatic_auth";

    /**
     * Cookie that has the OAuth token of the signed-in account.
     */
    private static final String OAUTH_TOKEN_COOKIE = "oauth_token";

    /**
     * Activity of MicroG that creates the Android account from an OAuth token.
     */
    private static final String MICRO_G_LOGIN_ACTIVITY = "org.microg.gms.auth.login.LoginActivity";

    /**
     * Extra of MicroG with the OAuth token. Without an email, MicroG exchanges it for the account.
     */
    private static final String MICRO_G_TOKEN_EXTRA = "masterToken";

    /**
     * Google serves the embedded Android sign-in page only when the user agent has this marker.
     */
    private static final String EMBEDDED_SIGN_IN_USER_AGENT_MARKER = " MinuteMaid";

    private YouTubeAccountSignIn() {
    }

    /**
     * Called when YouTube selects "Add account" or "Sign in" from its invisible add-account activity.
     * Must be called from the main thread.
     */
    public static void openForAccountAdd(Context context) {
        openForAccountAdd(context, true);
    }

    /**
     * Called from the account picker's click listener.
     */
    public static void openForAccountAddFromView(View view) {
        openForAccountAdd(view.getContext(), false);
    }

    /**
     * Called from account picker helpers that already have the host activity.
     */
    public static void openForAccountAddFromActivity(Activity activity) {
        openForAccountAdd(activity, false);
    }

    private static void openForAccountAdd(Context context, boolean closeHostActivity) {
        Activity activity = findActivity(context);
        if (activity == null) {
            Logger.printInfo(() -> "Could not find the activity for the account web sign-in");
            Utils.showToastLong(str("morphe_youtube_web_sign_in_error"));
            return;
        }

        installCrashLogHandler(activity);

        try {
            showSignIn(activity, closeHostActivity);
        } catch (Exception ex) {
            Logger.printException(() -> "Could not open the account web sign-in", ex);
            Utils.showToastLong(str("morphe_youtube_web_sign_in_error"));
            if (closeHostActivity) {
                activity.finish();
            }
        }
    }

    @Nullable
    private static Activity findActivity(Context context) {
        Context current = context;
        while (current instanceof ContextWrapper) {
            if (current instanceof Activity) {
                return (Activity) current;
            }
            current = ((ContextWrapper) current).getBaseContext();
        }
        if (current instanceof Activity) {
            return (Activity) current;
        }
        // The account picker's view may use an application or themed context.
        return Utils.getActivity();
    }

    /**
     * CrashLogPatch is injected into patched apps and is not a compile-time extension dependency.
     * Resolve it at runtime so every Add account entry path (Activity or View) installs the
     * uncaught-exception handler before starting the WebView flow.
     */
    private static void installCrashLogHandler(Activity activity) {
        try {
            Class<?> crashLogPatch = Class.forName("app.morphe.extension.shared.patches.CrashLogPatch");
            crashLogPatch.getMethod("setUncaughtExceptionHandler", Activity.class).invoke(null, activity);
        } catch (Exception ex) {
            Logger.printInfo(() -> "Could not install Morphe crash log handler", ex);
        } catch (LinkageError error) {
            Logger.printInfo(() -> "Morphe crash log handler is unavailable");
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private static void showSignIn(Activity activity, boolean closeHostActivity) {
        WebView webView;
        CookieManager cookieManager;
        try {
            // Use the application context rather than the Activity's themed/configuration
            // context. On Android 17, the latter can pass redirected host resources into the
            // WebView provider and make provider initialization fail.
            webView = MicroGSettingsBridge.createEmbeddedMicroGWebView(activity);
            cookieManager = CookieManager.getInstance();
        } catch (Exception ex) {
            Logger.printException(() -> "Could not create the account sign-in WebView", ex);
            boolean webViewInstalled;
            try {
                webViewInstalled = WebView.getCurrentWebViewPackage() != null;
            } catch (Exception ignored) {
                webViewInstalled = false;
            }
            String message = str(webViewInstalled
                    ? "morphe_youtube_web_sign_in_error"
                    : "morphe_spoof_video_streams_sign_in_mweb_toast_webview_missing");
            Throwable cause = ex;
            while (cause.getCause() != null && cause.getCause() != cause) {
                cause = cause.getCause();
            }
            String detail = cause.getClass().getSimpleName();
            String causeMessage = cause.getMessage();
            if (causeMessage != null && !causeMessage.trim().isEmpty()) {
                detail += ": " + causeMessage;
                if (detail.length() > 180) {
                    detail = detail.substring(0, 180) + "…";
                }
            }
            Utils.showToastLong(message + " (" + detail + ")");
            if (closeHostActivity) {
                activity.finish();
            }
            return;
        }

        WebSettings settings = webView.getSettings();
        boolean darkTheme = ThemeColorPatch.isDarkTheme();
        final int backgroundColor = darkTheme ? Color.BLACK : Color.WHITE;
        webView.setBackgroundColor(backgroundColor);
        updateWebViewTheme(settings, darkTheme);
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setSaveFormData(false);
        settings.setSupportMultipleWindows(false);
        // Google shows the embedded Android account page for this user agent.
        settings.setUserAgentString(buildUserAgent(activity, settings.getUserAgentString()));

        cookieManager.setAcceptCookie(true);
        cookieManager.setAcceptThirdPartyCookies(webView, true);

        Dialog dialog = new Dialog(activity, android.R.style.Theme_DeviceDefault_NoActionBar);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        webView.setFitsSystemWindows(false);
        android.widget.FrameLayout dialogRoot = new android.widget.FrameLayout(activity);
        dialogRoot.setBackgroundColor(backgroundColor);
        dialogRoot.setFitsSystemWindows(false);
        dialogRoot.addView(webView, new android.widget.FrameLayout.LayoutParams(
                MATCH_PARENT, MATCH_PARENT));
        dialog.setContentView(dialogRoot, new ViewGroup.LayoutParams(MATCH_PARENT, MATCH_PARENT));
        // Paint the status bar and the rest of the window with the page background so the
        // device theme color does not show as a strip above the sign-in page.
        applySignInWindowTheme(dialog, backgroundColor, darkTheme);
        dialog.setOnDismissListener(d -> {
            webView.stopLoading();
            webView.destroy();
            // The invisible activity that started this flow has nothing left to do.
            // The account picker activity must stay open.
            if (closeHostActivity) {
                activity.finish();
            }
        });

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri uri = request.getUrl();
                String scheme = uri.getScheme();
                if ("http".equals(scheme) || "https".equals(scheme)) {
                    return false;
                }
                // Help, privacy and similar links of the sign-in page.
                try {
                    activity.startActivity(new Intent(Intent.ACTION_VIEW, uri));
                } catch (Exception ex) {
                    Logger.printInfo(() -> "Could not open sign-in link", ex);
                }
                return true;
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                checkSignInFinished(activity, dialog, view, url, closeHostActivity);
            }

            @Override
            public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
                // All WebViews of the app share the renderer, which Android can stop to free memory.
                Logger.printInfo(() -> "Account web sign-in renderer is gone, crashed: " + detail.didCrash());
                if (dialog.isShowing()) {
                    dialog.dismiss();
                }
                return true;
            }
        });

        webView.addJavascriptInterface(new SignInBridge(activity, webView,
                () -> finishWithToken(activity, dialog, webView, closeHostActivity),
                () -> {
                    if (dialog.isShowing()) {
                        dialog.dismiss();
                    }
                }), "mm");

        dialog.setOnShowListener(d -> {
            dialog.getWindow().setLayout(MATCH_PARENT, MATCH_PARENT);
            applySignInWindowTheme(dialog, backgroundColor, darkTheme);
        });
        dialog.show();
        webView.loadUrl(buildSignInUrl());
        Logger.printDebug(() -> "Opened the account web sign-in");
    }

    @SuppressWarnings("deprecation")
    private static void applySignInWindowTheme(Dialog dialog, int backgroundColor, boolean darkTheme) {
        Window window = dialog.getWindow();
        if (window == null) return;

        window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
        // Extend the dialog window behind the status bar and display cutout. Without NO_LIMITS,
        // some Android versions keep a floating dialog clipped below the status bar, leaving the
        // host activity's colored status bar visible as a strip above the page.
        window.addFlags(WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS);
        window.clearFlags(WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS
                | WindowManager.LayoutParams.FLAG_TRANSLUCENT_NAVIGATION
                | WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        window.setBackgroundDrawable(new ColorDrawable(backgroundColor));
        // Android 15+ ignores an opaque status-bar color for edge-to-edge windows. Draw the
        // dialog behind the status bar instead, so its own background (not the host wallpaper)
        // fills the inset area.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.setDecorFitsSystemWindows(false);
            WindowManager.LayoutParams params = window.getAttributes();
            params.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
            window.setAttributes(params);
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            WindowManager.LayoutParams params = window.getAttributes();
            params.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            window.setAttributes(params);
        }
        // Prefer an explicit matching color where the platform still honors it. The decor is
        // also painted with the same color for Android versions that enforce edge-to-edge.
        window.setStatusBarColor(backgroundColor);
        window.setNavigationBarColor(backgroundColor);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.setStatusBarContrastEnforced(false);
            window.setNavigationBarContrastEnforced(false);
        }

        View decor = window.getDecorView();
        if (decor == null) return;
        decor.setFitsSystemWindows(false);
        decor.setBackgroundColor(backgroundColor);

        final boolean darkIcons = !darkTheme;
        final int lightBars = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
                | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        int flags = decor.getSystemUiVisibility();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            flags |= View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_STABLE;
        }
        decor.setSystemUiVisibility(darkIcons ? (flags | lightBars) : (flags & ~lightBars));
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            WindowInsetsController controller = window.getInsetsController();
            if (controller != null) {
                int appearanceMask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                        | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                controller.setSystemBarsAppearance(darkIcons ? appearanceMask : 0, appearanceMask);
            }
        }
    }

    private static String buildUserAgent(Activity activity, String webViewUserAgent) {
        // Same user agent as MicroG uses for the embedded account flow:
        // the WebView agent, the embedded setup marker, and the package that is signing in.
        String userAgent = webViewUserAgent;
        userAgent += EMBEDDED_SIGN_IN_USER_AGENT_MARKER;
        userAgent += " OcIdWebView ({\"os\":\"Android\",\"osVersion\":" + Build.VERSION.SDK_INT
                + ",\"app\":\"" + getAuthPackageName(activity) + "\",\"callingAppId\":\"\",\"isDarkTheme\":"
                + ThemeColorPatch.isDarkTheme() + "})";
        return userAgent;
    }

    @SuppressWarnings("deprecation")
    private static void updateWebViewTheme(WebSettings settings, boolean darkTheme) {
        if (Build.VERSION.SDK_INT >= 33) {
            settings.setAlgorithmicDarkeningAllowed(darkTheme);
        } else if (Build.VERSION.SDK_INT >= 29) {
            settings.setForceDark(darkTheme ? WebSettings.FORCE_DARK_ON : WebSettings.FORCE_DARK_OFF);
        }
    }

    @Nullable
    private static String getInstalledMicroGPackage(Context context) {
        for (String packageName : RisuMicroGSupportPatch.getMicroGPackageNames()) {
            try {
                context.getPackageManager().getPackageInfo(packageName, 0);
                return packageName;
            } catch (Exception ignored) {
                // Not installed, or not visible to this app.
            }
        }
        return null;
    }

    private static String getAuthPackageName(Context context) {
        String packageName = getInstalledMicroGPackage(context);
        if (packageName != null) return packageName;

        // Embedded GmsCore registers MicroG in the patched app itself.
        Intent probe = new Intent();
        probe.setClassName(context.getPackageName(), MICRO_G_LOGIN_ACTIVITY);
        if (context.getPackageManager().resolveActivity(probe, 0) != null) return context.getPackageName();

        return "com.google.android.gms";
    }

    private static String buildSignInUrl() {
        Locale locale = Locale.getDefault();
        return Uri.parse(EMBEDDED_SETUP_URL).buildUpon()
                .appendQueryParameter("source", "android")
                .appendQueryParameter("xoauth_display_name", "Android Device")
                .appendQueryParameter("lang", locale.getLanguage())
                .appendQueryParameter("cc", locale.getCountry().toLowerCase(Locale.US))
                .appendQueryParameter("langCountry", locale.toString().toLowerCase(Locale.US))
                .appendQueryParameter("hl", locale.toString().replace("_", "-"))
                .appendQueryParameter("tmpl", "new_account")
                .build()
                .toString();
    }

    private static boolean isSignInFinished(String url) {
        return url.contains("#close")
                || url.startsWith(GOOGLE_SUITE_URL)
                || url.startsWith(PROGRAMMATIC_AUTH_URL);
    }

    private static void checkSignInFinished(Activity activity, Dialog dialog, WebView webView,
                                            @Nullable String url, boolean closeHostActivity) {
        if (url == null || !dialog.isShowing() || !isSignInFinished(url)) {
            return;
        }
        finishWithToken(activity, dialog, webView, closeHostActivity);
    }

    /**
     * Reads the OAuth token of the signed-in account and hands it to MicroG,
     * which creates the Android account that YouTube uses.
     */
    private static void finishWithToken(Activity activity, Dialog dialog, WebView webView,
                                        boolean closeHostActivity) {
        if (!dialog.isShowing()) {
            return;
        }

        String token = readOauthToken();
        if (token == null) {
            Logger.printInfo(() -> "Account web sign-in finished without an OAuth token");
            Utils.showToastLong(str("morphe_youtube_web_sign_in_failed"));
            dialog.dismiss();
            return;
        }

        Logger.printInfo(() -> "Account web sign-in OAuth token received");
        webView.stopLoading();
        dialog.dismiss(); // Dismissing destroys our WebView in the main process.

        // Start MicroG only after our WebView has released Android WebView's shared data directory.
        // MicroG's embedded LoginActivity runs in :ui and creates its own WebView.
        activity.getWindow().getDecorView().post(() -> {
            if (!startMicroGAccountCreation(activity, token)) {
                Logger.printInfo(() -> "MicroG is not available for the embedded account web sign-in");
                Utils.showToastLong(str("morphe_youtube_web_sign_in_error"));
            }
        });
    }

    @Nullable
    private static String readOauthToken() {
        CookieManager cookieManager = CookieManager.getInstance();
        cookieManager.flush();
        String token = findCookie(cookieManager.getCookie(EMBEDDED_SETUP_URL), OAUTH_TOKEN_COOKIE);
        if (token == null) {
            token = findCookie(cookieManager.getCookie(PROGRAMMATIC_AUTH_URL), OAUTH_TOKEN_COOKIE);
        }
        if (token == null) {
            token = findCookie(cookieManager.getCookie("https://accounts.google.com/"), OAUTH_TOKEN_COOKIE);
        }
        return token;
    }

    @Nullable
    private static String findCookie(@Nullable String cookies, String name) {
        if (cookies == null) {
            return null;
        }
        for (String cookie : cookies.split(";")) {
            String trimmed = cookie.trim();
            if (trimmed.startsWith(name + "=")) {
                String value = trimmed.substring(name.length() + 1);
                return value.isEmpty() ? null : value;
            }
        }
        return null;
    }

    private static boolean startMicroGAccountCreation(Activity activity, String token) {
        Bundle accountOptions = new Bundle();
        accountOptions.putString(MICRO_G_TOKEN_EXTRA, token);

        try {
            AccountManager accountManager = AccountManager.get(activity);
            String accountType = RisuMicroGSupportPatch.getMicroGAccountType();
            Logger.printInfo(() -> "Starting embedded MicroG addAccount for account type " + accountType);
            accountManager.addAccount(
                    accountType,
                    null,
                    null,
                    accountOptions,
                    activity,
                    accountManagerFuture -> {
                        try {
                            Bundle result = accountManagerFuture.getResult();
                            boolean hasAccountName = result != null
                                    && result.containsKey(AccountManager.KEY_ACCOUNT_NAME);
                            boolean hasAccountType = result != null
                                    && result.containsKey(AccountManager.KEY_ACCOUNT_TYPE);
                            boolean hasIntent = result != null
                                    && result.containsKey(AccountManager.KEY_INTENT);
                            int errorCode = result == null ? -1 : result.getInt(AccountManager.KEY_ERROR_CODE, 0);
                            Logger.printInfo(() -> "Embedded MicroG addAccount callback"
                                    + " accountName=" + hasAccountName
                                    + ", accountType=" + hasAccountType
                                    + ", intent=" + hasIntent
                                    + ", errorCode=" + errorCode);
                        } catch (Exception exception) {
                            Logger.printException(() -> "Embedded MicroG addAccount callback failed", exception);
                        }
                    },
                    null
            );
            return true;
        } catch (RuntimeException exception) {
            Logger.printException(() -> "Could not start embedded MicroG addAccount", exception);
            return false;
        }
    }

    /**
     * JavaScript bridge that the embedded sign-in page expects, named "mm" as in MicroG.
     * Most methods are optional; the page uses them to draw the native part of the account UI.
     */
    private static final class SignInBridge {
        private final Context context;
        private final WebView webView;
        private final Runnable onFinished;
        private final Runnable onCancel;

        SignInBridge(Context context, WebView webView, Runnable onFinished, Runnable onCancel) {
            this.context = context;
            this.webView = webView;
            this.onFinished = onFinished;
            this.onCancel = onCancel;
        }

        @JavascriptInterface
        public void closeView() {
            // JavaScript interface methods run on a background thread.
            webView.post(onFinished);
        }

        @JavascriptInterface
        public String getAccounts() {
            JSONArray accounts = new JSONArray();
            try {
                AccountManager accountManager = AccountManager.get(context);
                for (Account account : accountManager.getAccountsByType(RisuMicroGSupportPatch.getMicroGAccountType())) {
                    accounts.put(account.name);
                }
            } catch (Exception ex) {
                Logger.printInfo(() -> "Could not read the accounts", ex);
            }
            return accounts.toString();
        }

        @JavascriptInterface
        public String getAllowedDomains() {
            return new JSONArray().toString();
        }

        @JavascriptInterface
        public String getFactoryResetChallenges() {
            return new JSONArray().toString();
        }

        @JavascriptInterface
        public String getAndroidId() {
            return null;
        }

        @JavascriptInterface
        public int getAuthModuleVersionCode() {
            return getPlayServicesVersionCode();
        }

        @JavascriptInterface
        public int getBuildVersionSdk() {
            return Build.VERSION.SDK_INT;
        }

        @JavascriptInterface
        public int getDeviceContactsCount() {
            return -1;
        }

        @JavascriptInterface
        public int getDeviceDataVersionInfo() {
            return 1;
        }

        @JavascriptInterface
        public int getPlayServicesVersionCode() {
            String packageName = getInstalledMicroGPackage(context);
            if (packageName == null) {
                return 0;
            }
            try {
                PackageInfo info = context.getPackageManager().getPackageInfo(packageName, 0);
                return (info.versionCode / 1000) * 1000;
            } catch (Exception ignored) {
                return 0;
            }
        }

        @JavascriptInterface
        public String getPhoneNumber() {
            return null;
        }

        @JavascriptInterface
        public String getSimSerial() {
            return null;
        }

        @JavascriptInterface
        public int getSimState() {
            return 0;
        }

        @JavascriptInterface
        public boolean hasPhoneNumber() {
            return false;
        }

        @JavascriptInterface
        public boolean hasTelephony() {
            return false;
        }

        @JavascriptInterface
        public boolean isUserOwner() {
            return true;
        }

        @JavascriptInterface
        public void getDroidGuardResult(String value) {
            webView.post(() -> webView.evaluateJavascript("window.setDgResult('null')", null));
        }

        @JavascriptInterface
        public void showView() {
            // The WebView is visible from the start.
        }

        @JavascriptInterface
        public void skipLogin() {
            webView.post(onCancel);
        }

        @JavascriptInterface
        public void startFido2SignRequest(String request) {
            webView.post(() -> webView.evaluateJavascript(
                    "window.setFido2SkResult({errorCode:9,errorMessage:'FIDO2 is not supported'})", null));
        }

        @JavascriptInterface
        public void setBackButtonEnabled(boolean enabled) {
        }

        @JavascriptInterface
        public void setPrimaryActionEnabled(boolean enabled) {
        }

        @JavascriptInterface
        public void setPrimaryActionLabel(String label, int action) {
        }

        @JavascriptInterface
        public void setSecondaryActionEnabled(boolean enabled) {
        }

        @JavascriptInterface
        public void setSecondaryActionLabel(String label, int action) {
        }

        @JavascriptInterface
        public void setAllActionsEnabled(boolean enabled) {
        }

        @JavascriptInterface
        public void setAccountIdentifier(String accountName) {
        }

        @JavascriptInterface
        public void setNewAccountCreated() {
        }

        @JavascriptInterface
        public void notifyOnTermsOfServiceAccepted() {
        }

        @JavascriptInterface
        public void backupSyncOptIn(String accountName) {
        }

        @JavascriptInterface
        public void cancelFido2SignRequest() {
        }

        @JavascriptInterface
        public void clearOldLoginAttempts() {
        }

        @JavascriptInterface
        public void fetchIIDToken(String entity) {
        }

        @JavascriptInterface
        public void addAccount(String json) {
        }

        @JavascriptInterface
        public void attemptLogin(String accountName, String password) {
        }

        @JavascriptInterface
        public void goBack() {
        }

        @JavascriptInterface
        public void hideKeyboard() {
        }

        @JavascriptInterface
        public void showKeyboard() {
        }

        @JavascriptInterface
        public void launchEmergencyDialer() {
        }

        @JavascriptInterface
        public void sendFido2SkUiEvent(String event) {
        }

        @JavascriptInterface
        public void log(String message) {
        }
    }
}
