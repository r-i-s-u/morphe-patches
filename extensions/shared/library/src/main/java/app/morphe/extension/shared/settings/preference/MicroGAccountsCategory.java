package app.morphe.extension.shared.settings.preference;

import android.accounts.Account;
import android.accounts.AccountManager;
import android.accounts.OnAccountsUpdateListener;
import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.os.Build;
import android.preference.Preference;
import android.preference.PreferenceScreen;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewGroup;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.ui.ActionSnackbar;
import app.morphe.extension.shared.ui.CustomDialog;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class MicroGAccountsCategory extends TitledPreferenceCategory {
    private AccountManager accountManager;
    private OnAccountsUpdateListener accountsListener;
    private final Set<String> pendingRemovals = new HashSet<>();

    private static String accountKey(Account account) {
        return account.name + "\u0000" + account.type;
    }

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
                    if (seen.add(accountKey(account))) accounts.add(account);
                }
                break;
            } catch (Exception ignored) { }
        }

        // Keep rows hidden while their removal is pending (or while the account manager still
        // returns an account that was just removed). Forget keys once the account is gone.
        pendingRemovals.retainAll(seen);
        for (Account account : accounts) {
            if (!pendingRemovals.contains(accountKey(account))) {
                addPreference(new MicroGAccountPreference(context, account, this));
            }
        }
    }

    void markPendingRemoval(Account account) {
        pendingRemovals.add(accountKey(account));
        refresh();
    }

    void cancelPendingRemoval(Account account) {
        pendingRemovals.remove(accountKey(account));
        refresh();
    }

    /**
     * Returns the root of the window that currently shows this category.
     * <p>
     * Nested preference screens are shown in their own dialog window. A snackbar added to the
     * activity content would be behind that dialog and not visible.
     */
    private ViewGroup findSnackbarContainer(Context context) {
        try {
            for (Preference preference = this; preference != null; preference = preference.getParent()) {
                if (preference instanceof PreferenceScreen screen) {
                    Dialog dialog = screen.getDialog();
                    if (dialog != null && dialog.isShowing()) {
                        View content = dialog.findViewById(android.R.id.content);
                        if (content instanceof ViewGroup group) {
                            return group;
                        }
                    }
                }
            }
        } catch (Exception ignored) { }

        Activity activity = Utils.findActivity(context);
        if (activity == null) {
            return null;
        }
        View content = activity.findViewById(android.R.id.content);
        return content instanceof ViewGroup group ? group : null;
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
            String message = "Account " + account.name + " removed";
            // Update the list immediately. Undo restores the row without removing the account;
            // timeout/dismiss removes the account while keeping the row hidden.
            owner.markPendingRemoval(account);
            boolean shown = ActionSnackbar.show(
                    context,
                    owner.findSnackbarContainer(context),
                    message,
                    "Undo",
                    () -> owner.cancelPendingRemoval(account),
                    () -> performRemoval(context)
            );
            if (!shown) {
                performRemoval(context);
                Utils.showToastShort(message);
            }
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
}
