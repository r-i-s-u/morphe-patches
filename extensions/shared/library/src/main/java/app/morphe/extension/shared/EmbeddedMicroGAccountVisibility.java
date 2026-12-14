package app.morphe.extension.shared;

import android.accounts.Account;
import android.accounts.AccountManager;
import android.content.ContentProvider;
import android.content.Context;
import android.os.Binder;
import android.os.Build;
import android.os.Process;

import java.util.Arrays;
import java.util.Map;

/** Makes the embedded MicroG account visible to its YouTube host package only. */
public final class EmbeddedMicroGAccountVisibility {
    private static final String EMBEDDED_ACCOUNT_TYPE = "app.rixhu";

    private EmbeddedMicroGAccountVisibility() {
    }

    /** Corrects Morphe's package spoof only for this embedded, same-UID account provider call. */
    public static String resolveAccountProviderPackage(Context context, String validatedPackage) {
        if (context != null && Binder.getCallingUid() == Process.myUid()) {
            return context.getPackageName();
        }
        return validatedPackage;
    }

    /** Makes an already-added embedded MicroG account visible before YouTube queries AccountManager. */
    public static void onHostApplicationCreate(Context context) {
        makeHostAccountsVisible(context, "application startup");
    }

    public static void logCloseWebSource(boolean programmaticAuth) {
        Logger.printInfo(() -> "Embedded MicroG closeWeb source="
                + (programmaticAuth ? "programmatic_auth" : "EmbeddedSetup"));
    }

    public static void logRetrieveRtTokenStarted(String oAuthToken) {
        int tokenLength = oAuthToken == null ? -1 : oAuthToken.length();
        boolean tokenPresent = oAuthToken != null && !oAuthToken.isEmpty();
        Logger.printInfo(() -> "Embedded MicroG retrieveRtToken called tokenPresent=" + tokenPresent
                + " tokenLength=" + tokenLength);
    }

    public static void logRetrieveRtTokenFailure(Throwable exception) {
        Logger.printException(() -> "Embedded MicroG retrieveRtToken failed", exception);
    }

    public static void logRetrieveGmsTokenStarted() {
        Logger.printInfo(() -> "Embedded MicroG retrieveGmsToken called");
    }

    public static void logRetrieveGmsTokenFailure(Throwable exception) {
        Logger.printException(() -> "Embedded MicroG retrieveGmsToken failed", exception);
    }

    public static void logSaveAccountCalled() {
        Logger.printInfo(() -> "Embedded MicroG saveAccount called");
    }

    /** Registers the account for the embedded host immediately after MicroG finishes sign-in. */
    public static void onMicroGAccountReady(Context context, Account account) {
        if (context == null || account == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
        try {
            String hostPackage = context.getPackageName();
            AccountManager accountManager = AccountManager.get(context);
            int oldVisibility = accountManager.getAccountVisibility(account, hostPackage);
            boolean updated = oldVisibility == AccountManager.VISIBILITY_VISIBLE
                    || accountManager.setAccountVisibility(
                            account,
                            hostPackage,
                            AccountManager.VISIBILITY_VISIBLE
                    );
            int newVisibility = accountManager.getAccountVisibility(account, hostPackage);
            boolean returnedByAccountManager = Arrays.asList(
                    accountManager.getAccountsByType(account.type)
            ).contains(account);
            String accountType = account.type;
            Logger.printInfo(() -> "Embedded MicroG sign-in account ready for " + hostPackage
                    + ": type=" + accountType + ", visibility=" + oldVisibility + "->" + newVisibility
                    + ", updated=" + updated + ", returnedByAccountManager=" + returnedByAccountManager);
        } catch (Exception exception) {
            Logger.printException(() -> "Embedded MicroG sign-in account registration failure", exception);
        }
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
            makeHostAccountsVisible(context, "provider query");
        } catch (Exception exception) {
            Logger.printException(() -> "Embedded MicroG account query visibility failure", exception);
        }
    }

    private static void makeHostAccountsVisible(Context context, String source) {
        if (context == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
        try {
            AccountManager accountManager = AccountManager.get(context);
            String hostPackage = context.getPackageName();
            // getAccountsByTypeForPackage filters hidden accounts. This visibility map includes
            // hidden accounts so they can be repaired before YouTube enumerates them.
            Map<Account, Integer> accounts = accountManager.getAccountsAndVisibilityForPackage(
                    hostPackage,
                    EMBEDDED_ACCOUNT_TYPE
            );
            int madeVisible = 0;
            for (Account account : accounts.keySet()) {
                if (accountManager.getAccountVisibility(account, hostPackage)
                        != AccountManager.VISIBILITY_VISIBLE
                        && accountManager.setAccountVisibility(
                                account,
                                hostPackage,
                                AccountManager.VISIBILITY_VISIBLE
                        )) {
                    madeVisible++;
                }
            }
            int visibleCount = madeVisible;
            int accountCount = accounts.size();
            Logger.printInfo(() -> "Embedded MicroG account visibility (" + source + ") for "
                    + hostPackage + ": " + accountCount + " account(s), "
                    + visibleCount + " visibility update(s)");
        } catch (Exception exception) {
            Logger.printException(() -> "Embedded MicroG account visibility failure (" + source + ")", exception);
        }
    }
}
