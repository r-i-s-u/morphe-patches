package app.morphe.extension.shared.settings;

import static java.lang.Boolean.FALSE;
import static java.lang.Boolean.TRUE;
import static app.morphe.extension.shared.patches.AppCheckPatch.IS_YOUTUBE_MUSIC;
import static app.morphe.extension.shared.settings.Setting.ImportExport;
import static app.morphe.extension.shared.settings.Setting.migrateOldSettingToNew;
import static app.morphe.extension.shared.settings.Setting.parent;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.patches.SplashAnimationPatch;
import app.morphe.extension.shared.patches.SplashAnimationPatch.SplashScreenAnimationStyle;
import app.morphe.extension.shared.spoof.MicroGStreamSpoofingPatch.MicroGStreamSpoofing;
import app.morphe.extension.shared.spoof.MicroGStreamSpoofingPatch.MicroGStreamSpoofingAvailability;
import app.morphe.extension.shared.spoof.MicroGStreamSpoofingPatch.SpoofVideoStreamsAvailability;
import app.morphe.extension.shared.spoof.MicroGStreamSpoofingPatch.StatsForNerdsAvailability;
import app.morphe.extension.shared.spoof.SpoofVideoStreamsPatch.JavaScriptClientAvailability;
import app.morphe.extension.shared.spoof.SpoofVideoStreamsPatch.JavaScriptVariantAvailability;
import app.morphe.extension.shared.spoof.SpoofVideoStreamsPatch.WebsiteClientAvailability;
import app.morphe.extension.shared.spoof.js.JavaScriptVariant;
import app.morphe.extension.shared.theme.ThemeColorPatch.ThemeColorDark;
import app.morphe.extension.shared.theme.ThemeColorPatch.ThemeColorLight;

/**
 * Settings shared by YouTube and YouTube Music.
 * <p>
 * To ensure this class is loaded when the UI is created, app specific setting bundles should extend
 * or reference this class.
 */
public class SharedYouTubeSettings extends BaseSettings {

    public static final BooleanSetting SETTINGS_INITIALIZED = new BooleanSetting("morphe_settings_initialized", FALSE, false, ImportExport.EXCLUDE);

    // Theme
    public static final EnumSetting<ThemeColorDark> THEME_COLOR_DARK = new EnumSetting<>("morphe_theme_color_dark", ThemeColorDark.PURE_BLACK, true);
    public static final EnumSetting<ThemeColorLight> THEME_COLOR_LIGHT = new EnumSetting<>("morphe_theme_color_light", ThemeColorLight.WHITE, true);
    public static final StringSetting THEME_COLOR_DARK_CUSTOM = new StringSetting("morphe_theme_color_dark_custom", "#0F0F0F", true);
    public static final StringSetting THEME_COLOR_LIGHT_CUSTOM = new StringSetting("morphe_theme_color_light_custom", "#FFFFFF", true);
    public static final StringSetting THEME_COLOR_DARK_FOREGROUND = new StringSetting("morphe_theme_color_dark_foreground", "#FFFFFF", true);
    public static final StringSetting THEME_COLOR_LIGHT_FOREGROUND = new StringSetting("morphe_theme_color_light_foreground", "#000000", true);
    public static final StringSetting THEME_COLOR_DARK_ACCENT = new StringSetting("morphe_theme_color_dark_accent", "#FF0000", true);
    public static final StringSetting THEME_COLOR_LIGHT_ACCENT = new StringSetting("morphe_theme_color_light_accent", "#FF0000", true);
    public static final BooleanSetting MUSIC_LIGHT_THEME = new BooleanSetting("morphe_music_light_theme", FALSE, true);
    public static final BooleanSetting THEME_COLOR_CHANGE_FOREGROUND = new BooleanSetting("morphe_theme_color_change_foreground", FALSE, true);
    public static final BooleanSetting THEME_LAST_USED_DARK_MODE = new BooleanSetting("morphe_theme_last_used_dark_mode", Utils.isDarkModeEnabled(), false, ImportExport.EXCLUDE);
    public static final IntegerSetting THEME_LAST_SPLASH_SCREEN_INDEX = new IntegerSetting("morphe_theme_last_splash_screen_index", -1, false, ImportExport.EXCLUDE);
    public static final EnumSetting<SplashScreenAnimationStyle> SPLASH_SCREEN_STYLE = new EnumSetting<>("morphe_splash_screen_style", SplashAnimationPatch.getDefaultStyle(), true);

    // MicroG
    public static final BooleanSetting MICROG_REMOTE_AUTH = new BooleanSetting("morphe_microg_remote_auth", TRUE, true);

    /**
     * Replaces {@link #SPOOF_VIDEO_STREAMS}, which is always off while this is not disabled.
     */
    public static final EnumSetting<MicroGStreamSpoofing> MICROG_STREAM_SPOOFING = new EnumSetting<>("morphe_microg_stream_spoofing", MicroGStreamSpoofing.getDefault(), true, new MicroGStreamSpoofingAvailability());
    public static final LongSetting MICROG_STREAM_SPOOFING_DIALOG_LAST_SHOWN = new LongSetting("morphe_microg_stream_spoofing_dialog_last_shown", 0L, false, ImportExport.EXCLUDE);

    // Spoof video streams
    public static final BooleanSetting SPOOF_VIDEO_STREAMS = new BooleanSetting("morphe_spoof_video_streams", TRUE, true, "morphe_spoof_video_streams_user_dialog_message", new SpoofVideoStreamsAvailability());
    public static final BooleanSetting SPOOF_VIDEO_STREAMS_STATS_FOR_NERDS = new BooleanSetting("morphe_spoof_video_streams_stats_for_nerds", TRUE, new StatsForNerdsAvailability());
    public static final BooleanSetting SPOOF_VIDEO_STREAMS_PLAYER_JS_QUACK = new BooleanSetting("morphe_spoof_video_streams_player_js_quack", TRUE, true, new JavaScriptClientAvailability());
    public static final EnumSetting<JavaScriptVariant> SPOOF_VIDEO_STREAMS_PLAYER_JS_VARIANT = new EnumSetting<>("morphe_spoof_video_streams_player_js_variant", JavaScriptVariant.HOUSE_BRAND, true, new JavaScriptVariantAvailability());
    public static final StringSetting SPOOF_VIDEO_STREAMS_PLAYER_JS_SCRIPTLETS = new StringSetting("morphe_spoof_video_streams_player_js_scriptlets", "", true, new JavaScriptVariantAvailability());
    public static final StringSetting SPOOF_VIDEO_STREAMS_WEBSITE_SCRIPTLETS = new StringSetting("morphe_spoof_video_streams_website_scriptlets", "", true, new WebsiteClientAvailability());
    public static final StringSetting SPOOF_VIDEO_STREAMS_PLAYER_JS_HASH_VALUE = new StringSetting("morphe_spoof_video_streams_player_js_hash_value", "", true, ImportExport.EXCLUDE);
    public static final LongSetting SPOOF_VIDEO_STREAMS_PLAYER_JS_SAVED_MILLISECONDS = new LongSetting("morphe_spoof_video_streams_player_js_saved_milliseconds", -1L, false, ImportExport.EXCLUDE);
    public static final StringSetting SPOOF_VIDEO_STREAMS_EDGE_VERSION = new StringSetting("morphe_spoof_video_streams_edge_version", "", false, ImportExport.EXCLUDE);
    public static final StringSetting SPOOF_VIDEO_STREAMS_WEBVIEW_VERSION = new StringSetting("morphe_spoof_video_streams_webview_version", "", false, ImportExport.EXCLUDE);
    public static final StringSetting SPOOF_VIDEO_STREAMS_WEBSITE_VERSION = new StringSetting("morphe_spoof_video_streams_website_version", "", false, ImportExport.EXCLUDE);
    public static final LongSetting SPOOF_VIDEO_STREAMS_WEBSITE_VERSION_SAVED_MILLISECONDS = new LongSetting("morphe_spoof_video_streams_website_version_saved_milliseconds", -1L, false, ImportExport.EXCLUDE);
    public static final StringSetting OAUTH2_REFRESH_TOKEN = new StringSetting("morphe_oauth2_refresh_token", "", false, ImportExport.EXCLUDE);
    public static final StringSetting SPOOF_VIDEO_STREAMS_CLIENT_IDS = new StringSetting("morphe_spoof_video_streams_clent_id", "", false, ImportExport.EXCLUDE);
    public static final BooleanSetting SPOOF_VIDEO_STREAMS_CLIENT_FAILING_DIALOG = new BooleanSetting("morphe_spoof_video_streams_client_failing_dialog", FALSE, false, ImportExport.EXCLUDE);
    public static final LongSetting SPOOF_VIDEO_STREAMS_CLIENT_FAILING_DIALOG_LAST_SHOWN = new LongSetting("morphe_spoof_video_streams_client_failing_dialog_last_shown", 0L, false, ImportExport.EXCLUDE);
    public static final BooleanSetting SPOOF_VIDEO_STREAMS_WEBVIEW_DIALOG = new BooleanSetting("morphe_spoof_video_streams_webview_dialog", TRUE, false, ImportExport.EXCLUDE);

    // Spoof app version
    public static final BooleanSetting SPOOF_APP_VERSION = new BooleanSetting("morphe_spoof_app_version", FALSE, true, "morphe_spoof_app_version_user_dialog_message");
    public static final StringSetting SPOOF_APP_VERSION_TARGET = new StringSetting("morphe_spoof_app_version_target", getDefaultSpoofAppVersionTarget(), true, parent(SPOOF_APP_VERSION));

    // MicroG update dialog state.
    public static final LongSetting GMS_CORE_UPDATE_DIALOG_LAST_SHOWN = new LongSetting("morphe_gms_core_update_dialog_last_shown", 0L, false, ImportExport.EXCLUDE);
    public static final StringSetting GMS_CORE_IGNORED_CONFLICTS = new StringSetting("morphe_gms_core_conflict_dialog_ignored", "", false, ImportExport.EXCLUDE);

    // Migration
    private static final BooleanSetting DEPRECATED_GMS_CORE_REMOTE_AUTH = new BooleanSetting("morphe_gms_core_remote_auth", TRUE, true);

    static {
        // The settings can be different after an import, such as the ones of YouTube in YouTube Music.
        if (!MICROG_STREAM_SPOOFING.isAvailable()) {
            if (MICROG_STREAM_SPOOFING.get() != MicroGStreamSpoofing.DISABLED) {
                MICROG_STREAM_SPOOFING.resetToDefault();
                SPOOF_VIDEO_STREAMS.save(true);
            }
        } else if (IS_YOUTUBE_MUSIC && MICROG_STREAM_SPOOFING.get() == MicroGStreamSpoofing.LOCAL) {
            MICROG_STREAM_SPOOFING.resetToDefault();
        }
        if (MICROG_STREAM_SPOOFING.get() != MicroGStreamSpoofing.DISABLED) {
            SPOOF_VIDEO_STREAMS.save(false);
        }

        migrateOldSettingToNew(DEPRECATED_GMS_CORE_REMOTE_AUTH, MICROG_REMOTE_AUTH);
    }

    @SuppressWarnings("SameReturnValue")
    private static String getDefaultSpoofAppVersionTarget() {
        return ""; // Modified during patching.
    }
}
