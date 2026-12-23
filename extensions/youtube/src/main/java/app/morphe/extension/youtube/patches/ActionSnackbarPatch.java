package app.morphe.extension.youtube.patches;

import android.animation.ObjectAnimator;
import android.animation.PropertyValuesHolder;
import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.TypedArray;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.WindowInsets;
import android.view.accessibility.AccessibilityManager;
import android.view.animation.Interpolator;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Arrays;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.ResourceType;
import app.morphe.extension.shared.ResourceUtils;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.ui.ActionSnackbar;
import app.morphe.extension.youtube.settings.Settings;

/**
 * Shows a snackbar with an action in YouTube's own snackbar view, so the Appearance > Snackbar
 * settings apply to it. Used while the Morphe settings screen is shown, where the activity has no
 * YouTube command router to run an AddToToastAction command with.
 */
@SuppressWarnings("unused")
public final class ActionSnackbarPatch {
    private static final String APP_SNACKBAR_CLASS =
            "com.google.android.apps.youtube.app.common.ui.bottomui.AppSnackbar";
    private static final String YOUTUBE_SNACKBAR_LAYOUT = "inset_youtube_snackbar";
    private static final String APP_SNACKBAR_LAYOUT = "inset_snackbar";
    private static final int DURATION_MS = 5000;
    private static final int ACCESSIBLE_DURATION_MS = 20000;
    private static final int ANIMATION_DURATION_MS = 300;

    /** The snackbar currently shown. Used only on the main thread. */
    private static Session current;

    private static final ActionSnackbar.Presenter PRESENTER =
            (context, container, message, actionLabel, onAction, onDismiss) -> {
                if (!Utils.isCurrentlyOnMainThread()) {
                    Utils.runOnMainThread(() -> {
                        if (!showOnMainThread(context, container, message, actionLabel,
                                onAction, onDismiss) && onDismiss != null) {
                            onDismiss.run();
                        }
                    });
                    return true;
                }

                return showOnMainThread(context, container, message, actionLabel,
                        onAction, onDismiss);
            };

    private ActionSnackbarPatch() {
    }

    private static boolean showOnMainThread(Context context, ViewGroup container,
                                            CharSequence message, CharSequence actionLabel,
                                            Runnable onAction, Runnable onDismiss) {
        if (Settings.HIDE_SNACKBAR.get()) {
            if (onDismiss != null) {
                onDismiss.run();
            }
            return true;
        }

        return show(context, container, message, actionLabel, onAction, onDismiss);
    }

    private static boolean show(Context context, ViewGroup container, CharSequence message,
                                CharSequence actionLabel, Runnable onAction,
                                Runnable onDismiss) {
        Activity activity = Utils.findActivity(context);
        if (activity == null) {
            return false;
        }

        // Nested preference screens are shown in their own dialog window. Attaching to the
        // activity content would put the snackbar behind that dialog.
        ViewGroup root = container != null
                ? container
                : activity.findViewById(android.R.id.content);
        if (root == null) {
            Logger.printException(() -> "App snackbar has no container");
            return false;
        }

        // A new snackbar commits an older removal that is still waiting.
        if (current != null) {
            current.finish(false);
        }

        Session session = null;
        View snackbar = createModernSnackbar(activity, root);
        if (snackbar != null) {
            Session modern = new Session(activity, root, snackbar, true, onAction, onDismiss);
            if (modern.bind(message, actionLabel)) {
                session = modern;
            }
        }

        if (session == null) {
            snackbar = createOldSnackbar(activity, root);
            if (snackbar == null) {
                return false;
            }
            Session fallback = new Session(activity, root, snackbar, false, onAction, onDismiss);
            if (!fallback.bind(message, actionLabel)) {
                return false;
            }
            session = fallback;
        }

        current = session;
        session.attach();
        return true;
    }

    private static View inflateSnackbar(Activity activity, ViewGroup root, String layoutName) {
        try {
            int layoutId = ResourceUtils.getIdentifier(
                    activity, ResourceType.LAYOUT, layoutName);
            if (layoutId != 0) {
                return LayoutInflater.from(activity).inflate(layoutId, root, false);
            }
        } catch (Throwable ex) {
            Logger.printException(() -> "App snackbar inflation failure", ex);
        }
        return null;
    }

    private static View createModernSnackbar(Activity activity, ViewGroup root) {
        // Prefer the layout YouTube itself inflates for its modern snackbar, which also applies
        // the native background, elevation, margins, typography and text colors.
        return inflateSnackbar(activity, root, YOUTUBE_SNACKBAR_LAYOUT);
    }

    private static View createOldSnackbar(Activity activity, ViewGroup root) {
        // Fall back to the older snackbar layout used by YouTube versions without the modern one.
        try {
            View inflated = inflateSnackbar(activity, root, APP_SNACKBAR_LAYOUT);
            if (inflated != null) {
                return inflated;
            }
        } catch (Throwable ignored) {
        }

        try {
            Class<?> snackbarClass = Class.forName(
                    APP_SNACKBAR_CLASS, true, activity.getClassLoader());
            Constructor<?> constructor = snackbarClass.getConstructor(Context.class);
            return (View) constructor.newInstance(activity);
        } catch (Throwable ex) {
            Logger.printException(() -> "App snackbar creation failure", ex);
            return null;
        }
    }

    private static Method findMethod(Class<?> clazz, String preferredName, Class<?>... parameters) {
        try {
            return clazz.getMethod(preferredName, parameters);
        } catch (NoSuchMethodException ignored) {
        }

        for (Method method : clazz.getMethods()) {
            if (method.getReturnType() == void.class
                    && Arrays.equals(method.getParameterTypes(), parameters)) {
                return method;
            }
        }
        return null;
    }

    private static Field findField(Class<?> clazz, String name) {
        try {
            return clazz.getField(name);
        } catch (NoSuchFieldException ignored) {
            return null;
        }
    }

    private static View findByField(Object target, String fieldName) {
        try {
            Field field = findField(target.getClass(), fieldName);
            if (field != null) {
                Object value = field.get(target);
                if (value instanceof View view) {
                    return view;
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static View findSnackbarChild(Context context, View root, String idName,
                                          String fieldName) {
        try {
            int id = ResourceUtils.getIdentifier(context, ResourceType.ID, idName);
            if (id != 0) {
                View view = root.findViewById(id);
                if (view != null) {
                    return view;
                }
            }
        } catch (Throwable ignored) {
        }
        return findByField(root, fieldName);
    }

    private static int dp(Activity activity, int value) {
        return Math.round(activity.getResources().getDisplayMetrics().density * value);
    }

    private static Interpolator snackbarInterpolator() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            return new PathInterpolator(0.2f, 0f, 0f, 1f);
        }
        return new android.view.animation.AccelerateDecelerateInterpolator();
    }

    private static int resolveThemeColor(Context context, String attrName, int fallback) {
        try {
            int attrId = ResourceUtils.getIdentifier(context, ResourceType.ATTR, attrName);
            if (attrId == 0) {
                return fallback;
            }
            TypedArray attrs = context.getTheme().obtainStyledAttributes(new int[]{attrId});
            try {
                return attrs.getColor(0, fallback);
            } finally {
                attrs.recycle();
            }
        } catch (Throwable ignored) {
            return fallback;
        }
    }

    private static void styleAction(Context context, TextView actionView) {
        // Native snackbar actions are not all caps. The old AppSnackbar action style was, which
        // made the text smaller and disabled its visible touch feedback.
        actionView.setAllCaps(false);
        actionView.setClickable(true);
        actionView.setFocusable(true);

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.LOLLIPOP) {
            return;
        }

        try {
            int rippleColor = resolveThemeColor(context, "ytTouchResponse", 0x33FFFFFF);
            if (rippleColor == 0) {
                rippleColor = 0x33FFFFFF;
            }

            // Clip the touch response to the rounded action shape, like the native snackbar.
            float radius = 100f * context.getResources().getDisplayMetrics().density;
            GradientDrawable mask = new GradientDrawable();
            mask.setShape(GradientDrawable.RECTANGLE);
            mask.setCornerRadius(radius);

            RippleDrawable ripple = new RippleDrawable(
                    ColorStateList.valueOf(rippleColor), null, mask);
            actionView.setBackground(ripple);
        } catch (Throwable ex) {
            Logger.printException(() -> "App snackbar action styling failure", ex);
        }
    }

    /**
     * Injection point.
     */
    public static void initialize() {
        ActionSnackbar.setPresenter(PRESENTER);
    }

    private static final class Session {
        private final Activity activity;
        private final ViewGroup root;
        private final View view;
        private final boolean modern;
        private final Runnable onAction;
        private final Runnable onDismiss;
        private final Runnable timeout = () -> finish(false);
        private ObjectAnimator animator;
        private boolean resolved;
        private boolean showStarted;

        Session(Activity activity, ViewGroup root, View view, boolean modern,
                Runnable onAction, Runnable onDismiss) {
            this.activity = activity;
            this.root = root;
            this.view = view;
            this.modern = modern;
            this.onAction = onAction;
            this.onDismiss = onDismiss;
        }

        boolean bind(CharSequence message, CharSequence actionLabel) {
            try {
                boolean bound = modern
                        ? bindModern(message, actionLabel)
                        : bindOld(message, actionLabel);
                if (!bound) {
                    return false;
                }
                return setupView();
            } catch (Throwable ex) {
                Logger.printException(() -> "App snackbar bind failure", ex);
                return false;
            }
        }

        private boolean bindModern(CharSequence message, CharSequence actionLabel) {
            View messageView = findSnackbarChild(activity, view, "message", "a");
            View actionView = findSnackbarChild(activity, view, "action", "b");
            if (messageView == null || actionView == null) {
                return false;
            }

            if (view instanceof LinearLayout layout) {
                layout.setOrientation(LinearLayout.HORIZONTAL);
            }
            Drawable background = null;
            try {
                Field backgroundField = findField(view.getClass(), "c");
                if (backgroundField != null && backgroundField.get(view) instanceof Drawable d) {
                    background = d;
                }
            } catch (Throwable ignored) {
            }
            if (background != null) {
                view.setBackground(background);
            }

            if (messageView instanceof TextView messageText) {
                messageText.setText(message);
                messageText.setMaxLines(3);
            } else {
                return false;
            }

            if (!(actionView instanceof TextView actionText)) {
                return false;
            }

            boolean hasAction = actionLabel != null && actionLabel.length() > 0;
            actionText.setText(hasAction ? actionLabel : "");
            if (hasAction) {
                styleAction(activity, actionText);
                actionText.setOnClickListener(v -> finish(true));
                actionText.setVisibility(View.VISIBLE);
            } else {
                actionText.setOnClickListener(null);
                actionText.setVisibility(View.GONE);
            }
            messageView.requestLayout();
            return true;
        }

        private boolean bindOld(CharSequence message, CharSequence actionLabel) {
            Method setContent = findMethod(view.getClass(), "d",
                    CharSequence.class, String.class, View.OnClickListener.class);
            if (setContent == null) {
                Logger.printException(() -> "App snackbar content method not found");
                return false;
            }
            String label = actionLabel == null ? "" : actionLabel.toString();
            try {
                setContent.invoke(view, message, label,
                        (View.OnClickListener) v -> finish(true));
            } catch (Throwable ex) {
                Logger.printException(() -> "App snackbar content binding failure", ex);
                return false;
            }
            return true;
        }

        private boolean setupView() {
            final int baseMarginBottom;
            ViewGroup.LayoutParams existing = view.getLayoutParams();
            FrameLayout.LayoutParams params;
            if (existing instanceof FrameLayout.LayoutParams frameParams) {
                params = frameParams;
                baseMarginBottom = params.bottomMargin;
            } else {
                int margin = dp(activity, 8);
                params = new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT);
                params.gravity = Gravity.BOTTOM;
                params.setMargins(margin, margin, margin, margin);
                baseMarginBottom = margin;
            }
            view.setLayoutParams(params);

            view.setOnApplyWindowInsetsListener((v, insets) -> {
                int bottomInset;
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    bottomInset = insets.getInsets(
                            WindowInsets.Type.navigationBars() | WindowInsets.Type.ime()).bottom;
                } else {
                    bottomInset = insets.getSystemWindowInsetBottom();
                }
                FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) v.getLayoutParams();
                lp.bottomMargin = baseMarginBottom + bottomInset;
                v.setLayoutParams(lp);
                return insets;
            });

            view.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                @Override
                public void onViewAttachedToWindow(View v) {
                }

                @Override
                public void onViewDetachedFromWindow(View v) {
                    if (!resolved) {
                        finish(false);
                    }
                }
            });
            return true;
        }

        void attach() {
            view.setVisibility(View.VISIBLE);
            view.setAlpha(0f);
            root.addView(view);
            view.requestApplyInsets();

            AccessibilityManager accessibility = (AccessibilityManager)
                    activity.getSystemService(Context.ACCESSIBILITY_SERVICE);
            boolean accessible = accessibility != null && accessibility.isEnabled()
                    && accessibility.isTouchExplorationEnabled();
            view.postDelayed(timeout, accessible ? ACCESSIBLE_DURATION_MS : DURATION_MS);

            // Wait until the view has been laid out so the slide starts from its real height.
            view.post(() -> {
                if (resolved || showStarted) {
                    return;
                }
                if (view.getHeight() > 0) {
                    startShowAnimation();
                    return;
                }
                view.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
                    @Override
                    public void onLayoutChange(View v, int left, int top, int right, int bottom,
                                               int oldLeft, int oldTop, int oldRight, int oldBottom) {
                        if (!resolved && !showStarted && v.getHeight() > 0) {
                            v.removeOnLayoutChangeListener(this);
                            startShowAnimation();
                        }
                    }
                });
            });
        }

        private void startShowAnimation() {
            if (resolved || showStarted) {
                return;
            }
            showStarted = true;

            int height = view.getHeight();
            if (height <= 0) {
                height = view.getMeasuredHeight();
            }
            if (height <= 0) {
                height = dp(activity, 56);
            }

            view.setVisibility(View.VISIBLE);
            view.setAlpha(0f);
            view.setTranslationY(height);

            animator = ObjectAnimator.ofPropertyValuesHolder(view,
                    PropertyValuesHolder.ofFloat(View.ALPHA, 0f, 1f),
                    PropertyValuesHolder.ofFloat(View.TRANSLATION_Y, (float) height, 0f));
            animator.setInterpolator(snackbarInterpolator());
            animator.setDuration(ANIMATION_DURATION_MS);
            animator.start();
        }

        void finish(boolean action) {
            if (resolved) {
                return;
            }
            resolved = true;
            view.removeCallbacks(timeout);
            if (current == this) {
                current = null;
            }
            dismissView();
            if (action) {
                if (onAction != null) {
                    onAction.run();
                }
            } else {
                if (onDismiss != null) {
                    onDismiss.run();
                }
            }
        }

        private void dismissView() {
            if (animator != null) {
                animator.cancel();
                animator = null;
            }
            if (!showStarted) {
                removeView();
                return;
            }

            int height = view.getHeight();
            if (height <= 0) {
                height = view.getMeasuredHeight();
            }
            if (height <= 0) {
                height = dp(activity, 56);
            }

            ObjectAnimator hide = ObjectAnimator.ofPropertyValuesHolder(view,
                    PropertyValuesHolder.ofFloat(View.ALPHA, view.getAlpha(), 0f),
                    PropertyValuesHolder.ofFloat(View.TRANSLATION_Y,
                            view.getTranslationY(), (float) height));
            hide.setInterpolator(snackbarInterpolator());
            hide.setDuration(ANIMATION_DURATION_MS);
            hide.addListener(new android.animation.AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(android.animation.Animator animation) {
                    removeView();
                }
            });
            hide.start();
            // Safety net in case the animator is cancelled by the view being detached.
            view.postDelayed(this::removeView, ANIMATION_DURATION_MS + 50);
        }

        private void removeView() {
            ViewParent parent = view.getParent();
            if (parent instanceof ViewGroup) {
                ((ViewGroup) parent).removeView(view);
            }
        }
    }
}
