package app.morphe.risu.patches.shared.misc.gms

import app.morphe.patcher.patch.patch
import app.morphe.risu.patches.shared.misc.settings.MORPHE_PRIVACY_SCREEN_KEY
import app.morphe.risu.patches.shared.misc.settings.writeAddOnPreferences
import app.morphe.risu.patches.shared.misc.settings.preference.BasePreferenceScreen
import app.morphe.risu.patches.shared.misc.settings.preference.NonInteractivePreference

/**
 * Adds a preference to guide the user through re-assigning app links
 * from the original package to the patched package.
 *
 * The preference is written to the add-on declaration during execute, before the official
 * settings patch finalizes and merges that declaration into its privacy screen.
 *
 * @param fromPackageName The original unpatched app package name.
 * @param screen The in-memory privacy screen used by the MicroG resource patch.
 */
internal fun linkHandlingPatch(
    fromPackageName: String,
    screen: BasePreferenceScreen.Screen,
) = patch {
    execute {
        val preference = NonInteractivePreference(
            key = "morphe_link_handling:$fromPackageName",
            titleKey = "morphe_link_handling_title",
            summaryKey = "morphe_link_handling_summary",
            tag = "app.morphe.extension.shared.settings.preference.LinkHandlingPreference",
            selectable = true,
        )

        screen.addPreferences(preference)

        writeAddOnPreferences(
            screenKey = screen.key ?: MORPHE_PRIVACY_SCREEN_KEY,
            preferences = listOf(preference),
        )
    }
}
