package app.morphe.extension.shared;

import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Binder;
import android.os.Process;

/** Adapts MicroG account-provider calls for the merged YouTube host package. */
public final class EmbeddedMicroGAccountProvider {
    private EmbeddedMicroGAccountProvider() {
    }

    /** Corrects Morphe's package spoof only for this embedded, same-UID account provider call. */
    public static String resolveAccountProviderPackage(Context context, String validatedPackage) {
        if (context != null && Binder.getCallingUid() == Process.myUid()) {
            return context.getPackageName();
        }
        return validatedPackage;
    }

    /**
     * The embedded provider and YouTube share one package/UID. Android can still deny the
     * host's GET_ACCOUNTS permission at runtime, which makes MicroG throw before it returns
     * the already-added account. Permit only this same-UID embedded call; preserve MicroG's
     * Google-package permission result so its independent visibility policy stays unchanged.
     */
    public static int allowEmbeddedHostGetAccounts(Context context, int permissionResult) {
        if (context != null && Binder.getCallingUid() == Process.myUid()) {
            return PackageManager.PERMISSION_GRANTED;
        }
        return permissionResult;
    }

}
