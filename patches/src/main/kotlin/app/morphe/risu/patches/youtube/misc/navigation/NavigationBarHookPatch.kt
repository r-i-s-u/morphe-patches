/*
 * Copyright 2026 Morphe.
 * https://github.com/MorpheApp/morphe-patches
 *
 * Original hard forked code:
 * https://github.com/ReVanced/revanced-patches/commit/724e6d61b2ecd868c1a9a37d465a688e83a74799
 *
 * See the included NOTICE file for GPLv3 Section 7 terms that apply to Morphe contributions.
 */

package app.morphe.risu.patches.youtube.misc.navigation

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.InstructionLocation.MatchAfterImmediately
import app.morphe.patcher.anyInstruction
import app.morphe.patcher.extensions.InstructionExtensions.addInstruction
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.fieldAccess
import app.morphe.patcher.opcode
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.patch
import app.morphe.patcher.util.addInstructionsAtControlFlowLabel
import app.morphe.patcher.util.addPatchInterface
import app.morphe.patcher.util.getReference
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.risu.patches.youtube.misc.backgesture.addBackPressedHook
import app.morphe.risu.patches.youtube.misc.backgesture.addPredictiveBackGestureHook
import app.morphe.risu.patches.youtube.misc.backgesture.backGesturePatch
import app.morphe.risu.patches.youtube.misc.extension.sharedExtensionPatch
import app.morphe.risu.patches.youtube.misc.playertype.playerTypeHookPatch
import app.morphe.risu.patches.youtube.misc.playservice.is_20_28_or_greater
import app.morphe.risu.patches.youtube.misc.playservice.is_21_35_or_greater
import app.morphe.risu.patches.youtube.misc.playservice.is_21_43_or_greater
import app.morphe.risu.patches.youtube.misc.playservice.versionCheckPatch
import app.morphe.risu.patches.youtube.shared.ActionBarSearchResultsFingerprint
import app.morphe.util.ResourceGroup
import app.morphe.util.copyResources
import app.morphe.util.findInstructionIndicesReversedOrThrow
import app.morphe.util.indexOfFirstInstructionOrThrow
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.BuilderInstruction
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.util.MethodUtil
import java.lang.ref.WeakReference

internal const val EXTENSION_CLASS =
    "Lapp/morphe/extension/youtube/shared/NavigationBar;"
internal const val EXTENSION_NAVIGATION_BUTTON_CLASS =
    $$"Lapp/morphe/extension/youtube/shared/NavigationBar$NavigationButton;"
private const val EXTENSION_TOOLBAR_INTERFACE =
    $$"Lapp/morphe/extension/youtube/shared/NavigationBar$AppCompatToolbarPatchInterface;"

private lateinit var bottomBarContainerMethodRef: WeakReference<MutableMethod>
private lateinit var bottomBarContainerInstruction: BuilderInstruction
private var bottomBarContainerRegister = -1
private var bottomBarContainerOffset = 0

fun addBottomBarContainerHook(
    descriptor: String,
    highPriority: Boolean = false
) {
    // Other patches can add instructions to the start of the method, so the index is not constant.
    val instructionIndex = bottomBarContainerInstruction.location.index
    val insertIndex = if (highPriority) {
        instructionIndex - bottomBarContainerOffset
    } else {
        instructionIndex
    }

    bottomBarContainerMethodRef.get()!!.addInstruction(
        insertIndex,
        "invoke-static { v$bottomBarContainerRegister }, $descriptor"
    )

    bottomBarContainerOffset++
}

val navigationBarHookPatch = patch(description = "Hooks the active navigation or search bar.") {
    dependsOn(
        sharedExtensionPatch,
        versionCheckPatch,
        backGesturePatch,
        playerTypeHookPatch, // Required to detect the search bar in all situations.
        patch {
            // Copy missing notification icon.
            execute {
                copyResources(
                    "navigationbuttons",
                    ResourceGroup(
                        "drawable",
                        "morphe_fill_bell_cairo_black_24.xml"
                    )
                )
            }
        }
    )

    execute {
        fun MutableMethod.addHook(hook: NavigationHook, insertPredicate: Instruction.() -> Boolean) {
            val filtered = instructions.filter(insertPredicate)
            if (filtered.isEmpty()) throw PatchException("Could not find insert indexes")
            filtered.forEach {
                val insertIndex = it.location.index + 2
                val register = getInstruction<OneRegisterInstruction>(insertIndex - 1).registerA

                addInstruction(
                    insertIndex,
                    "invoke-static { v$register }, " +
                        "$EXTENSION_CLASS->${hook.methodName}(${hook.parameters})V",
                )
            }
        }

        InitializeButtonsFingerprint.method.apply {
            // Hook the current navigation bar enum value. Note, the 'You' tab does not have an enum value.
            val navigationEnumClassName = NavigationEnumFingerprint.classDef.type
            addHook(NavigationHook.SET_LAST_APP_NAVIGATION_ENUM) {
                opcode == Opcode.INVOKE_STATIC &&
                    getReference<MethodReference>()?.definingClass == navigationEnumClassName
            }

            // Hook the creation of navigation tab views.
            if (!is_21_43_or_greater) {
                val drawableTabMethod = PivotBarButtonsCreateDrawableViewFingerprint.method
                addHook(NavigationHook.NAVIGATION_TAB_LOADED) predicate@{
                    MethodUtil.methodSignaturesMatch(
                        getReference<MethodReference>() ?: return@predicate false,
                        drawableTabMethod,
                    )
                }
            }

            if (!is_20_28_or_greater) {
                val imageResourceIntTabMethod = PivotBarButtonsCreateResourceIntViewFingerprint.originalMethod
                addHook(NavigationHook.NAVIGATION_TAB_LOADED) predicate@{
                    MethodUtil.methodSignaturesMatch(
                        getReference<MethodReference>() ?: return@predicate false,
                        imageResourceIntTabMethod,
                    )
                }
            }

            val imageResourceTabMethod = PivotBarButtonsCreateResourceStyledViewFingerprint.originalMethod
            addHook(NavigationHook.NAVIGATION_IMAGE_RESOURCE_TAB_LOADED) predicate@{
                MethodUtil.methodSignaturesMatch(
                    getReference<MethodReference>() ?: return@predicate false,
                    imageResourceTabMethod,
                )
            }
        }

        PivotBarButtonsViewSetSelectedFingerprint.let {
            it.method.apply {
                val index = it.instructionMatches.first().index
                val instruction = getInstruction<FiveRegisterInstruction>(index)
                val viewRegister = instruction.registerC
                val isSelectedRegister = instruction.registerD

                addInstruction(
                    index + 1,
                    "invoke-static { v$viewRegister, v$isSelectedRegister }, " +
                            "$EXTENSION_CLASS->navigationTabSelected(Landroid/view/View;Z)V",
                )
            }
        }

        // Hook the selected tab of pages with tabs. Needed to detect the Subscriptions tab
        // at the top of Home, with the A/B layout that moves Subscriptions from the navigation bar.
        if (is_21_35_or_greater) {
            TabListControllerTabSelectedFingerprint.let {
                it.method.apply {
                    val index = it.instructionMatches.first().index
                    val tabIdentifierRegister = getInstruction<TwoRegisterInstruction>(index).registerA

                    addInstruction(
                        index + 1,
                        "invoke-static { p0, v$tabIdentifierRegister }, " +
                                "$EXTENSION_CLASS->browseTabSelected(Ljava/lang/Object;Ljava/lang/String;)V"
                    )
                }
            }
        }

        // Hook onto navigation bar touches. Needed to detect a tap on the selected
        // navigation button closes the search, as the button is not selected again,
        // and to keep the navigation bar the replaced raw coordinates below are relative to.
        PivotBarDispatchTouchEventFingerprint.method.addInstruction(
            0,
            "invoke-static/range { p0 .. p1 }, $EXTENSION_CLASS->navigationBarTouched(Landroid/view/View;Landroid/view/MotionEvent;)V",
        )

        // The navigation bar finds the button under a touch from the raw coordinates of the touch,
        // which are wrong in a scaled window, such as the floating window of some devices.
        // Replace them with coordinates found from the touch relative to the navigation bar.
        listOf(
            PivotBarGestureSingleTapUpFingerprint,
            PivotBarGestureShowPressFingerprint,
            PivotBarLongPressButtonFingerprint,
            PivotBarDispatchScrollFingerprint
        ).forEach { fingerprint ->
            fingerprint.method.apply {
                findInstructionIndicesReversedOrThrow {
                    val reference = getReference<MethodReference>()
                    reference?.definingClass == "Landroid/view/MotionEvent;"
                            && (reference.name == "getRawX" || reference.name == "getRawY")
                }.forEach { index ->
                    val instruction = getInstruction<FiveRegisterInstruction>(index)
                    val register = instruction.registerC
                    // X or Y.
                    val axis = instruction.getReference<MethodReference>()!!.name.removePrefix("getRaw")

                    replaceInstruction(
                        index,
                        "invoke-static { v$register }, " +
                                "$EXTENSION_CLASS->getTouchRaw$axis(Landroid/view/MotionEvent;)F"
                    )
                }
            }
        }

        // Hook onto back button pressed. Needed to fix race problem with
        // Litho filtering based on navigation tab before the tab is updated.
        addBackPressedHook(EXTENSION_CLASS)
        addPredictiveBackGestureHook(EXTENSION_CLASS)

        // Hook the search bar.

        // Two different layouts are used at the hooked code.
        // Insert before the first ViewGroup method call after inflating,
        // so this works regardless which layout is used.
        ActionBarSearchResultsFingerprint.let {
            it.clearMatch()
            it.method.apply {
                val instructionIndex = it.instructionMatches[1].index
                val viewRegister = getInstruction<FiveRegisterInstruction>(instructionIndex).registerC

                addInstruction(
                    instructionIndex,
                    "invoke-static { v$viewRegister }, " +
                            "$EXTENSION_CLASS->searchBarResultsViewLoaded(Landroid/view/View;)V",
                )
            }
        }

        // Hook the back button visibility.

        ToolbarLayoutFingerprint.let {
            it.method.apply {
                val index = it.instructionMatches.last().index
                val register = getInstruction<OneRegisterInstruction>(index).registerA

                addInstruction(
                    index + 1,
                    "invoke-static { v$register }, $EXTENSION_CLASS->setToolbar(Landroid/widget/FrameLayout;)V"
                )
            }
        }

        // Add interface for extensions code to call obfuscated methods.
        AppCompatToolbarBackButtonFingerprint.let {
            it.classDef.apply {
                addPatchInterface(EXTENSION_TOOLBAR_INTERFACE, "patch_getNavigationIcon", it.originalMethod)
            }
        }
        InitializeBottomBarContainerFingerprint.let {
            it.method.apply {
                bottomBarContainerMethodRef = WeakReference(this)
                val index = it.instructionMatches.last().index
                bottomBarContainerInstruction = getInstruction<BuilderInstruction>(index)
                bottomBarContainerRegister = getInstruction<FiveRegisterInstruction>(index).registerC
            }
        }

        // Fix YT bug of notification tab missing the filled icon.
        val cairoNotificationEnumReference = ImageEnumConstructorFingerprint
            .instructionMatches.last().getInstruction<ReferenceInstruction>().reference

        SetEnumMapFingerprint.let {
            it.method.apply {
                val setEnumIntegerIndex = it.instructionMatches.last().index
                val enumMapRegister = getInstruction<FiveRegisterInstruction>(setEnumIntegerIndex).registerC
                val insertIndex = setEnumIntegerIndex + 1

                addInstructions(
                    insertIndex,
                    """
                        sget-object t0, $cairoNotificationEnumReference
                        invoke-static { v$enumMapRegister, t0 }, $EXTENSION_CLASS->setCairoNotificationFilledIcon(Ljava/util/EnumMap;Ljava/lang/Enum;)V
                    """
                )
            }
        }
    }
}

private enum class NavigationHook(val methodName: String, val parameters: String) {
    SET_LAST_APP_NAVIGATION_ENUM("setLastAppNavigationEnum", "Ljava/lang/Enum;"),
    NAVIGATION_TAB_LOADED("navigationTabLoaded", "Landroid/view/View;"),
    NAVIGATION_IMAGE_RESOURCE_TAB_LOADED("navigationImageResourceTabLoaded", "Landroid/view/View;"),
}
