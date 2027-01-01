/*
 * Copyright 2026 Morphe.
 * https://github.com/MorpheApp/morphe-patches/pull/6375
 *
 * See the included NOTICE file for GPLv3 Section 7 terms that apply to this code.
 */

package app.morphe.risu.patches.youtube.misc.litho.rendernext

import app.morphe.patcher.extensions.InstructionExtensions.addInstruction
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.patch.classDefByOrNull
import app.morphe.patcher.patch.patch
import app.morphe.patcher.util.addInstructionsAtControlFlowLabel
import app.morphe.patcher.util.addPatchInterface
import app.morphe.patcher.util.getReference
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patcher.util.registersUsed
import app.morphe.risu.patches.shared.misc.litho.context.EXTENSION_CONTEXT_INTERFACE
import app.morphe.risu.patches.shared.misc.proto.ParsedMessageEncodeFingerprint
import app.morphe.risu.patches.youtube.misc.extension.sharedExtensionPatch
import app.morphe.risu.patches.youtube.misc.playservice.is_20_51_or_greater
import app.morphe.risu.patches.youtube.misc.playservice.is_21_13_or_greater
import app.morphe.risu.patches.youtube.misc.playservice.is_21_17_or_greater
import app.morphe.risu.patches.youtube.misc.playservice.is_21_23_or_greater
import app.morphe.risu.patches.youtube.misc.playservice.is_21_28_or_greater
import app.morphe.risu.patches.youtube.misc.playservice.is_21_32_or_greater
import app.morphe.risu.patches.youtube.misc.playservice.is_21_42_or_greater
import app.morphe.risu.patches.youtube.misc.playservice.is_21_43_or_greater
import app.morphe.risu.patches.youtube.misc.playservice.versionCheckPatch
import app.morphe.util.findInstructionIndicesReversedOrThrow
import app.morphe.util.indexOfFirstInstructionOrThrow
import app.morphe.util.indexOfFirstInstructionReversedOrThrow
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

private const val EXTENSION_CLASS =
    "Lapp/morphe/extension/shared/patches/RenderNextElementsPatch;"

private const val EXTENSION_PAINT_UNITS_INTERFACE =
    $$"Lapp/morphe/extension/shared/patches/RenderNextElementsPatch$PaintUnitsInterface;"

private const val EXTENSION_PAINT_UNIT_INTERFACE =
    $$"Lapp/morphe/extension/shared/patches/RenderNextElementsPatch$PaintUnitInterface;"

private const val EXTENSION_IMAGE_PAINT_UNIT_INTERFACE =
    $$"Lapp/morphe/extension/shared/patches/RenderNextElementsPatch$ImagePaintUnitInterface;"

private const val EXTENSION_ANIMATION_PAINT_UNIT_INTERFACE =
    $$"Lapp/morphe/extension/shared/patches/RenderNextElementsPatch$AnimationPaintUnitInterface;"

private const val EXTENSION_NODE_VIEW_INTERFACE =
    $$"Lapp/morphe/extension/shared/patches/RenderNextElementsPatch$NodeViewInterface;"

private const val EXTENSION_SINGLE_PAINT_UNIT_INTERFACE =
    $$"Lapp/morphe/extension/shared/patches/RenderNextElementsPatch$SinglePaintUnitInterface;"

private const val EXTENSION_BACKGROUND_PAINT_UNIT_INTERFACE =
    $$"Lapp/morphe/extension/shared/patches/RenderNextElementsPatch$BackgroundPaintUnitInterface;"

private const val EXTENSION_PAINT_UNIT_LAYER_INTERFACE =
    $$"Lapp/morphe/extension/shared/patches/RenderNextElementsPatch$PaintUnitLayerInterface;"

private const val EXTENSION_NODE_TREE_PROCESSOR_INTERFACE =
    $$"Lapp/morphe/extension/shared/patches/RenderNextElementsPatch$NodeTreeProcessorInterface;"

private const val EXTENSION_ROOT_VIEW_INTERFACE =
    $$"Lapp/morphe/extension/shared/patches/RenderNextElementsPatch$RootViewInterface;"

private const val EXTENSION_PARSED_MESSAGE_INTERFACE =
    $$"Lapp/morphe/extension/shared/patches/RenderNextElementsPatch$ParsedMessageInterface;"

private const val EXTENSION_TEXT_PAINT_UNIT_INTERFACE =
    $$"Lapp/morphe/extension/shared/patches/RenderNextElementsPatch$TextPaintUnitInterface;"

/**
 * Lets the extension read the texts drawn by the views of the app, which are rendered either
 * with Litho or with RenderNext. RenderNext draws the texts and images as paint units of the views.
 */
/**
 * Calls a static method with the RenderNext view group, the root view of an element or a node view group in it,
 * once it has laid out its children.
 *
 * @param methodDescriptor A method that takes a [android.view.ViewGroup] and returns void.
 */
internal fun hookRenderNextLayout(methodDescriptor: String) {
    PaintUnitOwnerLayoutFingerprint.matchAll().forEach {
        it.method.apply {
            findInstructionIndicesReversedOrThrow(Opcode.RETURN_VOID).forEach { index ->
                addInstruction(index, "invoke-static { p0 }, $methodDescriptor")
            }
        }
    }
}

/**
 * Calls a static method with the touches of the RenderNext view groups, before they are given to their children.
 * The view groups dispatch their touches themselves since 20.51. The patch must depend on [renderNextHookPatch].
 *
 * @param methodDescriptor A method that takes the [android.view.ViewGroup] and the [android.view.MotionEvent],
 *                         and returns if the touch was handled and must not be given to the children.
 */
internal fun hookRenderNextTouch(methodDescriptor: String) {
    if (!is_20_51_or_greater) return

    PaintUnitOwnerTouchFingerprint.matchAll().forEach {
        it.method.hookTouch(methodDescriptor)
    }
}

/**
 * Calls a static method at the start of a method that dispatches the touches of a view group,
 * see [hookRenderNextTouch].
 */
internal fun MutableMethod.hookTouch(methodDescriptor: String) {
    addInstructions(
        0,
        """
            invoke-static { p0, p1 }, $methodDescriptor
            move-result t0
            if-eqz t0, :original
            return t0
            :original
            nop
        """
    )
}

/**
 * Hooks the background colors that RenderNext draws, like
 * [app.morphe.risu.patches.shared.layout.theme.lithoDrawableColorHook] does for Litho.
 * The color is hooked every time it is drawn, so a view is invalidated to choose its colors again.
 * The patch must depend on [renderNextHookPatch].
 *
 * @param methodDescriptor A method that takes the background paint unit and its color, and returns the color to draw.
 */
internal fun hookRenderNextBackgroundColor(methodDescriptor: String) {
    BackgroundPaintUnitDrawFingerprint.let {
        it.method.apply {
            val paintIndex = it.instructionMatches.first().index
            val setColor = getInstruction<FiveRegisterInstruction>(indexOfBackgroundSetColor(paintIndex))
            // The paint is read into its register after the hook.
            val freeRegister = setColor.registerC
            val colorRegister = setColor.registerD

            addInstructionsAtControlFlowLabel(
                paintIndex,
                """
                    move-object/from16 v$freeRegister, p0
                    invoke-static { v$freeRegister, v$colorRegister }, $methodDescriptor
                    move-result v$colorRegister
                """
            )
        }
    }
}

/**
 * Hooks the background colors that RenderNext draws after the hooks of [hookRenderNextBackgroundColor], like
 * [app.morphe.risu.patches.shared.layout.theme.lithoColorOverrideHook] does for Litho.
 * The patch must depend on [renderNextHookPatch].
 *
 * @param methodDescriptor A method that takes the color and returns the color to draw.
 */
internal fun overrideRenderNextBackgroundColor(methodDescriptor: String) {
    BackgroundPaintUnitDrawFingerprint.let {
        it.method.apply {
            val setColorIndex = indexOfBackgroundSetColor(it.instructionMatches.first().index)
            val colorRegister = getInstruction<FiveRegisterInstruction>(setColorIndex).registerD

            // The other hooks are added before the paint is read.
            addInstructions(
                setColorIndex,
                """
                    invoke-static { v$colorRegister }, $methodDescriptor
                    move-result v$colorRegister
                """
            )
        }
    }
}

/**
 * The index of the color of the background paint unit, which the hooks that are already added have moved.
 */
private fun MutableMethod.indexOfBackgroundSetColor(paintIndex: Int) =
    indexOfFirstInstructionOrThrow(paintIndex) {
        getReference<MethodReference>()?.toString() == "Landroid/graphics/Paint;->setColor(I)V"
    }

/**
 * Hooks the images that RenderNext draws. The patch must depend on [renderNextHookPatch].
 *
 * @param methodDescriptor A method that takes the image paint unit and the [android.graphics.Canvas],
 *                         and returns if RenderNext must not draw the image.
 */
internal fun hookRenderNextImageDraw(methodDescriptor: String) {
    ImagePaintUnitDrawFingerprint.matchAll().forEach {
        it.method.addInstructions(
            0,
            """
                invoke-static/range { p0 .. p1 }, $methodDescriptor
                move-result v0
                if-eqz v0, :draw_image
                return-void
                :draw_image
                nop
            """
        )
    }
}

/**
 * Hooks the texts that RenderNext lays out, like [app.morphe.risu.patches.shared.misc.textcomponent.hookLithoSpannableString]
 * does for Litho. The extension method gets the context of the whole element, see
 * RenderNextElementsPatch.getRunningProcessorContext(), and is not called for a text without one.
 * The patch must depend on [renderNextHookPatch].
 */
internal fun hookRenderNextSpannableString(
    classDescriptor: String,
    methodName: String = "onLithoTextLoaded",
) {
    // The element of a processor is known only from 21.13.
    if (!is_21_13_or_greater) return

    RenderNextStyledTextFingerprint.matchAll().forEach { match ->
        match.method.apply {
            findInstructionIndicesReversedOrThrow(Opcode.RETURN_OBJECT).forEach { index ->
                val register = getInstruction<OneRegisterInstruction>(index).registerA
                addInstructionsAtControlFlowLabel(
                    index,
                    """
                        invoke-static { }, $EXTENSION_CLASS->getRunningProcessorContext()$EXTENSION_CONTEXT_INTERFACE
                        move-result-object t0
                        if-eqz t0, :no_context_$index
                        invoke-static { t0, v$register }, $classDescriptor->$methodName(${EXTENSION_CONTEXT_INTERFACE}Ljava/lang/CharSequence;)Ljava/lang/CharSequence;
                        move-result-object v$register
                        :no_context_$index
                        nop
                    """
                )
            }
        }
    }
}
