package app.morphe.extension.youtube.patches;

import android.app.Activity;
import android.content.Context;
import android.os.Build;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.WindowInsets;
import android.view.accessibility.AccessibilityManager;
import android.widget.FrameLayout;

import java.lang.reflect.Constructor;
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
    private static final String SNACKBAR_LAYOUT = "inset_snackbar";
    private static final int DURATION_MS = 5000;
    private static final int ACCESSIBLE_DURATION_MS = 20000;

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

        final View snackbar = createSnackbar(activity, root);
        if (snackbar == null) {
            return false;
        }

        Session session = new Session(activity, root, snackbar, onAction, onDismiss);
        if (!session.bind(message, actionLabel)) {
            return false;
        }

        current = session;
        session.attach();
        return true;
    }

    private static View createSnackbar(Activity activity, ViewGroup root) {
        // Prefer the layout YouTube itself inflates for its snackbar, which also applies the
        // native background, elevation, margins and text colors.
        try {
            int layoutId = ResourceUtils.getIdentifier(
                    activity, ResourceType.LAYOUT, SNACKBAR_LAYOUT);
            if (layoutId != 0) {
                View inflated = LayoutInflater.from(activity).inflate(layoutId, root, false);
                if (inflated != null) {
                    return inflated;
                }
            }
        } catch (Throwable ex) {
            Logger.printException(() -> "App snackbar inflation failure", ex);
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

    private static int dp(Activity activity, int value) {
        return Math.round(activity.getResources().getDisplayMetrics().density * value);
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
        private final Runnable onAction;
        private final Runnable onDismiss;
        private final Runnable timeout = () -> finish(false);
        private boolean resolved;

        Session(Activity activity, ViewGroup root, View view,
                Runnable onAction, Runnable onDismiss) {
            this.activity = activity;
            this.root = root;
            this.view = view;
            this.onAction = onAction;
            this.onDismiss = onDismiss;
        }

        boolean bind(CharSequence message, CharSequence actionLabel) {
            try {
                Method setContent = findMethod(view.getClass(), "d",
                        CharSequence.class, String.class, View.OnClickListener.class);
                if (setContent == null) {
                    Logger.printException(() -> "App snackbar content method not found");
                    return false;
                }
                String label = actionLabel == null ? "" : actionLabel.toString();
                setContent.invoke(view, message, label,
                        (View.OnClickListener) v -> finish(true));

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
                        v.setAlpha(0f);
                        v.animate().alpha(1f).setDuration(150).start();
                    }

                    @Override
                    public void onViewDetachedFromWindow(View v) {
                        if (!resolved) {
                            finish(false);
                        }
                    }
                });
                return true;
            } catch (Throwable ex) {
                Logger.printException(() -> "App snackbar bind failure", ex);
                return false;
            }
        }

        void attach() {
            view.setVisibility(View.VISIBLE);
            root.addView(view);
            view.requestApplyInsets();

            AccessibilityManager accessibility = (AccessibilityManager)
                    activity.getSystemService(Context.ACCESSIBILITY_SERVICE);
            boolean accessible = accessibility != null && accessibility.isEnabled()
                    && accessibility.isTouchExplorationEnabled();
            view.postDelayed(timeout, accessible ? ACCESSIBLE_DURATION_MS : DURATION_MS);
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
            try {
                Method hide = findMethod(view.getClass(), "c");
                if (hide != null) {
                    hide.invoke(view);
                    view.postDelayed(this::removeView, 300);
                    return;
                }
            } catch (Throwable ignored) {
            }
            removeView();
        }

        private void removeView() {
            ViewParent parent = view.getParent();
            if (parent instanceof ViewGroup) {
                ((ViewGroup) parent).removeView(view);
            }
        }
    }
}
