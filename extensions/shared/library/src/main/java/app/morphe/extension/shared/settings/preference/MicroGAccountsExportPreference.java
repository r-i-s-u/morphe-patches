package app.morphe.extension.shared.settings.preference;

import android.content.Context;
import android.content.Intent;
import android.preference.Preference;
import android.util.AttributeSet;

import app.morphe.extension.shared.ui.CustomDialog;

public class MicroGAccountsExportPreference extends Preference {
    public static final int REQUEST_CODE = 49;

    public MicroGAccountsExportPreference(Context context) { super(context); init(); }
    public MicroGAccountsExportPreference(Context context, AttributeSet attrs) { super(context, attrs); init(); }
    public MicroGAccountsExportPreference(Context context, AttributeSet attrs, int defStyleAttr) { super(context, attrs, defStyleAttr); init(); }
    public MicroGAccountsExportPreference(Context context, AttributeSet attrs, int defStyleAttr, int defStyleRes) { super(context, attrs, defStyleAttr, defStyleRes); init(); }

    private void init() { setPersistent(false); }

    @Override protected void onClick() {
        new CustomDialog.Builder(getContext())
                .setTitle("Back up accounts")
                .setMessage("Exported account data may contain sensitive authentication information.")
                .setOkButton(getContext().getString(android.R.string.ok), this::startExport)
                .setCancelButton()
                .show();
    }

    private void startExport() {
        AbstractPreferenceFragment fragment = AbstractPreferenceFragment.instance.get();
        if (fragment == null) return;
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("application/json");
        intent.putExtra(Intent.EXTRA_TITLE, "microg-accounts.json");
        fragment.startActivityForResult(intent, REQUEST_CODE);
    }

    public static void handleResult(Context context, android.net.Uri uri) { MicroGAccountsBackupSupport.exportAccountsTo(context, uri); }
}
