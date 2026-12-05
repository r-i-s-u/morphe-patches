package app.morphe.extension.shared;

import android.accounts.Account;
import android.accounts.AccountManager;
import android.content.ContentProvider;
import android.content.Context;
import android.os.Binder;
import android.os.Build;
import android.os.Process;

import java.util.Map;

/** Makes the embedded MicroG account visible to its YouTube host package only. */
public final class EmbeddedMicroGAccountVisibility {
    private static final String EMBEDDED_ACCOUNT_TYPE = "app.rixhu";

    private EmbeddedMicroGAccountVisibility() {
    }

    /**
     * Restore the real package identity for the embedded account provider's local YouTube call.
     * MicroG still validates the Binder caller first; calls from other UIDs keep that validated
     * caller package unchanged.
     */
    public static String resolveAccountProviderPackage(Context context, String validatedPackage) {
        if (context != null && Binder.getCallingUid() == Process.myUid()) {
            return context.getPackageName();
        }
        return validatedPackage;
    }

    public static void beforeAccountQuery(ContentProvider provider, String method, String requestedType) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return;
        }
        if (!"get_accounts".equals(method) || requestedType == null
                || !(EMBEDDED_ACCOUNT_TYPE.equals(requestedType)
                || requestedType.startsWith(EMBEDDED_ACCOUNT_TYPE + "."))) {
            return;
        }

        try {
            Context context = provider.getContext();
            if (context == null) return;
            AccountManager accountManager = AccountManager.get(context);
            String hostPackage = context.getPackageName();
            // getAccountsByTypeForPackage filters out hidden accounts, so it cannot repair
            // the exact visibility state that prevents YouTube from seeing an existing account.
            Map<Account, Integer> accounts = accountManager.getAccountsAndVisibilityForPackage(
                    hostPackage,
                    EMBEDDED_ACCOUNT_TYPE
            );
            int madeVisible = 0;
            for (Account account : accounts.keySet()) {
                if (accountManager.getAccountVisibility(account, hostPackage)
                        != AccountManager.VISIBILITY_VISIBLE) {
                    accountManager.setAccountVisibility(
                            account,
                            hostPackage,
                            AccountManager.VISIBILITY_VISIBLE
                    );
                    madeVisible++;
                }
            }
            int visibleCount = madeVisible;
            int accountCount = accounts.size();
            Logger.printInfo(() -> "Embedded MicroG account query for " + hostPackage + ": "
                    + accountCount + " account(s), " + visibleCount + " visibility update(s)");
        } catch (Exception exception) {
            Logger.printException(() -> "Embedded MicroG account query visibility failure", exception);
        }
    }
}
