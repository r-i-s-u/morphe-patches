package app.morphe.extension.shared.settings.preference;

import android.content.Context;
import android.preference.ListPreference;
import android.util.AttributeSet;

public class MicroGListPreference extends ListPreference {
    public MicroGListPreference(Context context) { super(context); init(context); }
    public MicroGListPreference(Context context, AttributeSet attrs) { super(context, attrs); init(context); }
    public MicroGListPreference(Context context, AttributeSet attrs, int defStyleAttr) { super(context, attrs, defStyleAttr); init(context); }
    public MicroGListPreference(Context context, AttributeSet attrs, int defStyleAttr, int defStyleRes) { super(context, attrs, defStyleAttr, defStyleRes); init(context); }

    private void init(Context context) {
        setPersistent(false);
        setOnPreferenceChangeListener((preference, newValue) -> {
            MicroGSettingsBridge.setString(context, preference.getKey(), newValue == null ? "" : newValue.toString());
            return true;
        });
    }

    @Override protected void onAttachedToActivity() {
        super.onAttachedToActivity();
        String key = getKey();
        if ("pref_device_profile".equals(key)) {
            MicroGSettingsBridge.populateDeviceProfile(this);
        } else {
            setValue(MicroGSettingsBridge.getString(getContext(), key, getValue() == null ? "" : getValue()));
        }
    }
}
