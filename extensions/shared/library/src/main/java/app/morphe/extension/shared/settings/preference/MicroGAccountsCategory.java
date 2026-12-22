package app.morphe.extension.shared.settings.preference;

import android.accounts.Account;
import android.accounts.AccountManager;
import android.accounts.OnAccountsUpdateListener;
import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.preference.Preference;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.WindowInsets;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.ui.CustomDialog;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class MicroGAccountsCategory extends TitledPreferenceCategory {
    private AccountManager accountManager;
    private OnAccountsUpdateListener accountsListener;

    public MicroGAccountsCategory(Context context) { super(context); }
    public MicroGAccountsCategory(Context context, AttributeSet attrs) { super(context, attrs); }
    public MicroGAccountsCategory(Context context, AttributeSet attrs, int defStyleAttr) { super(context, attrs, defStyleAttr); }
    public MicroGAccountsCategory(Context context, AttributeSet attrs, int defStyleAttr, int defStyleRes) { super(context, attrs, defStyleAttr, defStyleRes); }

    @Override protected void onAttachedToActivity() {
        super.onAttachedToActivity();
        try {
            accountManager = AccountManager.get(getContext());
            if (accountsListener == null) {
                accountsListener = accounts -> refresh();
                accountManager.addOnAccountsUpdatedListener(accountsListener, null, true);
                return;
            }
        } catch (Exception ignored) { }
        refresh();
    }

    @Override protected void onPrepareForRemoval() {
        if (accountManager != null && accountsListener != null) {
            try { accountManager.removeOnAccountsUpdatedListener(accountsListener); } catch (Exception ignored) { }
            accountsListener = null;
        }
        super.onPrepareForRemoval();
    }

    public void refresh() {
        Context context = getContext();
        removeAll();
        List<Account> accounts = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        AccountManager manager;
        try {
            manager = AccountManager.get(context);
        } catch (Exception e) {
            return;
        }
        List<String> accountTypes = new ArrayList<>();
        accountTypes.add("app.music");
        accountTypes.add("app.revanced");
        accountTypes.add(context.getPackageName());
        for (String accountType : accountTypes) {
            try {
                Account[] found = manager.getAccountsByType(accountType);
                if (found.length == 0) continue;
                for (Account account : found) {
                    if (seen.add(account.name + "\u0000" + account.type)) accounts.add(account);
                }
                break;
            } catch (Exception ignored) { }
        }
        for (Account account : accounts) addPreference(new MicroGAccountPreference(context, account, this));
    }

    private static final class MicroGAccountPreference extends Preference {
        private final Account account;
        private final MicroGAccountsCategory owner;

        MicroGAccountPreference(Context context, Account account, MicroGAccountsCategory owner) {
            super(context);
            this.account = account;
            this.owner = owner;
            setPersistent(false);
            setKey("account:" + account.name);
            setTitle(account.name);
        }

        @Override protected void onClick() {
            Context context = getContext();
            new CustomDialog.Builder(context)
                    .setTitle("Remove account")
                    .setMessage(account.name)
                    .setOkButton(context.getString(android.R.string.ok), () -> removeWithUndo(context))
                    .setCancelButton()
                    .show();
        }

        private void removeWithUndo(Context context) {
            UndoSnackbar.show(
                    context,
                    "Account " + account.name + " removed",
                    "Undo",
                    null,
                    () -> performRemoval(context)
            );
        }

        private void performRemoval(Context context) {
            try {
                AccountManager manager = AccountManager.get(context);
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP_MR1) {
                    manager.removeAccountExplicitly(account);
                } else {
                    manager.removeAccount(account, null, null);
                }
            } catch (Exception ex) {
                Logger.printException(() -> "Failed to remove account", ex);
            }
            try {
                owner.refresh();
            } catch (Exception ignored) { }
        }
    }

    /**
     * A self-contained undo snackbar, shown above the activity content until it times out,
     * is dismissed, or the undo action is pressed. Removing the account is deferred until the
     * snackbar finishes without undo, so pressing undo keeps the account intact.
     */
    private static final class UndoSnackbar {
        private static final int DURATION_MS = 5000;
        private static final int BACKGROUND_COLOR = 0xFF323232;
        private static final int TEXT_COLOR = Color.WHITE;
        private static final int ACTION_COLOR = 0xFF8AB4F8;

        private static UndoSnackbar current;

        private final View view;
        private final Runnable onUndo;
        private final Runnable onCommit;
        private final Runnable timeout = () -> finish(false);
        private boolean resolved;

        static void show(Context context, CharSequence message, CharSequence actionText,
                         Runnable onUndo, Runnable onCommit) {
            Activity activity = Utils.findActivity(context);
            ViewGroup root = activity == null ? null : activity.findViewById(android.R.id.content);
            if (root == null) {
                if (onCommit != null) onCommit.run();
                return;
            }
            if (current != null) current.finish(false);

            UndoSnackbar snackbar = new UndoSnackbar(activity, message, actionText, onUndo, onCommit);
            current = snackbar;
            root.addView(snackbar.view);
            snackbar.view.requestApplyInsets();
            snackbar.view.postDelayed(snackbar.timeout, DURATION_MS);
        }

        private UndoSnackbar(Activity activity, CharSequence message, CharSequence actionText,
                             Runnable onUndo, Runnable onCommit) {
            this.onUndo = onUndo;
            this.onCommit = onCommit;

            final float density = activity.getResources().getDisplayMetrics().density;
            final int paddingH = dp(density, 16);
            final int paddingV = dp(density, 12);
            final int marginH = dp(density, 12);
            final int baseMarginBottom = dp(density, 12);

            LinearLayout layout = new LinearLayout(activity);
            layout.setOrientation(LinearLayout.HORIZONTAL);
            layout.setGravity(Gravity.CENTER_VERTICAL);
            layout.setPadding(paddingH, paddingV, paddingH, paddingV);
            layout.setElevation(dp(density, 6));

            GradientDrawable background = new GradientDrawable();
            background.setShape(GradientDrawable.RECTANGLE);
            background.setCornerRadius(dp(density, 4));
            background.setColor(BACKGROUND_COLOR);
            layout.setBackground(background);

            TextView text = new TextView(activity);
            text.setText(message);
            text.setTextColor(TEXT_COLOR);
            text.setTextSize(14);
            text.setMaxLines(2);
            text.setEllipsize(TextUtils.TruncateAt.END);
            layout.addView(text, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            TextView action = new TextView(activity);
            action.setText(actionText);
            action.setAllCaps(true);
            action.setTextColor(ACTION_COLOR);
            action.setTextSize(14);
            action.setTypeface(null, Typeface.BOLD);
            action.setPadding(dp(density, 8), dp(density, 4), dp(density, 8), dp(density, 4));
            action.setClickable(true);
            action.setFocusable(true);
            action.setOnClickListener(v -> finish(true));
            LinearLayout.LayoutParams actionParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            actionParams.setMarginStart(dp(density, 8));
            layout.addView(action, actionParams);

            FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            params.gravity = Gravity.BOTTOM;
            params.setMargins(marginH, 0, marginH, baseMarginBottom);
            layout.setLayoutParams(params);

            layout.setOnApplyWindowInsetsListener((v, insets) -> {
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
            layout.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                @Override public void onViewAttachedToWindow(View v) {
                    v.setAlpha(0f);
                    v.animate().alpha(1f).setDuration(150).start();
                }

                @Override public void onViewDetachedFromWindow(View v) {
                    finish(false);
                }
            });

            this.view = layout;
        }

        private static int dp(float density, int value) {
            return Math.round(density * value);
        }

        private void finish(boolean undo) {
            if (resolved) return;
            resolved = true;
            view.removeCallbacks(timeout);
            ViewParent parent = view.getParent();
            if (parent instanceof ViewGroup) {
                ((ViewGroup) parent).removeView(view);
            }
            if (current == this) current = null;
            if (undo) {
                if (onUndo != null) onUndo.run();
            } else {
                if (onCommit != null) onCommit.run();
            }
        }
    }
}
