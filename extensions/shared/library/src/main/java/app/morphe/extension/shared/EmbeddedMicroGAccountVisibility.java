package app.morphe.extension.shared;

import android.accounts.Account;
import android.accounts.AccountManager;
import android.content.ContentProvider;
import android.content.Context;
import android.os.Build;

/** Makes the embedded MicroG account visible to its YouTube host package only. */
public final class EmbeddedMicroGAccountVisibility {
    private static final String EMBEDDED_ACCOUNT_TYPE = "app.rixhu";

    private EmbeddedMicroGAccountVisibility() {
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
            // This code runs inside MicroG's authenticator package, which can enumerate its
            // own accounts even when the host app's per-package visibility is hidden.
            Account[] accounts = accountManager.getAccountsByType(EMBEDDED_ACCOUNT_TYPE);
            int madeVisible = 0;
            for (Account account : accounts) {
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
            int accountCount = accounts.length;
            Logger.printInfo(() -> "Embedded MicroG account query for " + hostPackage + ": "
                    + accountCount + " account(s), " + visibleCount + " visibility update(s)");
        } catch (Exception exception) {
            Logger.printException(() -> "Embedded MicroG account query visibility failure", exception);
        }
    }
}
