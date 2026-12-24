package app.morphe.extension.shared.settings.preference;

import android.content.Context;
import android.util.AttributeSet;

@SuppressWarnings("deprecation")
public class MicroGListPreference extends CustomDialogListPreference {
    public MicroGListPreference(Context context) { super(context); init(context); }
    public MicroGListPreference(Context context, AttributeSet attrs) { super(context, attrs); init(context); }
    public MicroGListPreference(Context context, AttributeSet attrs, int defStyleAttr) { super(context, attrs, defStyleAttr); init(context); }
    public MicroGListPreference(Context context, AttributeSet attrs, int defStyleAttr, int defStyleRes) { super(context, attrs, defStyleAttr, defStyleRes); init(context); }

    private void init(Context context) {
        setPersistent(false);
        setOnPreferenceChangeListener((preference, newValue) -> {
            String value = newValue == null ? "" : newValue.toString();
            MicroGSettingsBridge.setString(context, preference.getKey(), value);
            updateSummaryForValue(value);
            return true;
        });
    }

    @Override
    public boolean tracksNewEntries() {
        return false;
    }

    @Override
    protected void onAttachedToActivity() {
        super.onAttachedToActivity();
        String key = getKey();
        if ("pref_device_profile".equals(key)) {
            MicroGSettingsBridge.populateDeviceProfile(this);
        } else {
            String current = getValue();
            setValue(MicroGSettingsBridge.getString(getContext(), key, current == null ? "" : current));
        }
        updateSummaryForValue(getValue());
    }

    private void updateSummaryForValue(String value) {
        if (value == null) value = "";
        String key = getKey();
        if (key != null && key.startsWith("gcm_network_")) {
            String summary = MicroGSettingsBridge.formatGcmNetworkSummary(getContext(), key, value);
            if (summary != null) {
                setSummary(summary);
                return;
            }
        }
        CharSequence[] entries = getEntries();
        CharSequence[] values = getEntryValues();
        if (entries != null && values != null) {
            for (int i = 0; i < values.length && i < entries.length; i++) {
                if (value.equals(String.valueOf(values[i]))) {
                    setSummary(entries[i]);
                    return;
                }
            }
        }
        if (!value.isEmpty()) setSummary(value);
    }
}
