package app.morphe.extension.shared.ui;

import android.content.Context;

import app.morphe.extension.shared.Logger;

/**
 * Shows a snackbar with an action in the host app's own snackbar UI.
 * <p>
 * Each app registers a presenter, since the host snackbar is app-specific. If no presenter is
 * registered, or it cannot show the snackbar, the caller can fall back to its own behavior.
 */
public final class ActionSnackbar {
    public interface Presenter {
        /**
         * Shows the snackbar and returns whether it was shown.
         * <p>
         * The presenter must call exactly one of the callbacks: the action callback if the action
         * is clicked, or the dismiss callback if the snackbar is dismissed without that action.
         */
        boolean show(Context context, CharSequence message, CharSequence actionLabel,
                     Runnable onAction, Runnable onDismiss);
    }

    private static volatile Presenter presenter;

    private ActionSnackbar() {
    }

    public static void setPresenter(Presenter presenter) {
        ActionSnackbar.presenter = presenter;
    }

    public static boolean show(Context context, CharSequence message, CharSequence actionLabel,
                               Runnable onAction, Runnable onDismiss) {
        Presenter current = presenter;
        if (current == null) {
            return false;
        }
        try {
            return current.show(context, message, actionLabel, onAction, onDismiss);
        } catch (Exception ex) {
            Logger.printException(() -> "ActionSnackbar show failure", ex);
            return false;
        }
    }
}
