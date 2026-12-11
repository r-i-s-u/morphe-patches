package app.morphe.extension.shared.settings.preference;

import android.accounts.Account;
import android.accounts.AccountManager;
import android.app.AlertDialog;
import android.content.Context;
import android.os.Build;
import android.preference.Preference;
import android.preference.PreferenceCategory;
import android.util.AttributeSet;

public class MicroGAccountsCategory extends PreferenceCategory {
    public MicroGAccountsCategory(Context context) { super(context); }
    public MicroGAccountsCategory(Context context, AttributeSet attrs) { super(context, attrs); }
    public MicroGAccountsCategory(Context context, AttributeSet attrs, int defStyleAttr) { super(context, attrs, defStyleAttr); }
    public MicroGAccountsCategory(Context context, AttributeSet attrs, int defStyleAttr, int defStyleRes) { super(context, attrs, defStyleAttr, defStyleRes); }

    @Override protected void onAttachedToActivity() {
        super.onAttachedToActivity();
        refresh();
    }

    public void refresh() {
        Context context = getContext();
        removeAll();
        Account[] accounts;
        try { accounts = AccountManager.get(context).getAccountsByType(context.getPackageName()); }
        catch (Exception e) { accounts = new Account[0]; }
        if (accounts.length == 0) return;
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
            setSummary(account.name);
        }

        @Override protected void onClick() {
            Context context = getContext();
            new AlertDialog.Builder(context)
                    .setTitle("Remove account")
                    .setMessage(account.name)
                    .setPositiveButton(android.R.string.ok, (dialog, which) -> {
                        try {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP_MR1) AccountManager.get(context).removeAccountExplicitly(account);
                            else AccountManager.get(context).removeAccount(account, null, null);
                        } catch (Exception ignored) { }
                        owner.refresh();
                    })
                    .setNegativeButton(android.R.string.cancel, null)
                    .show();
        }
    }
}
