package app.morphe.risu.patches.music.misc.extension

import app.morphe.risu.patches.music.misc.extension.hooks.youTubeMusicApplicationInitHook
import app.morphe.risu.patches.music.misc.extension.hooks.youTubeMusicApplicationInitOnCreateHook
import app.morphe.patches.all.misc.extension.sharedExtensionPatch

val sharedExtensionPatch = sharedExtensionPatch(
    listOf("music", "shared-youtube"),
    youTubeMusicApplicationInitHook,
    youTubeMusicApplicationInitOnCreateHook
)
