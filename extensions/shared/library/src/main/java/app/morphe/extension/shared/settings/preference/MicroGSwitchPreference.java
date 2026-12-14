package app.morphe.extension.shared.settings.preference;

import android.content.Context;
import android.preference.SwitchPreference;
import android.util.AttributeSet;

public class MicroGSwitchPreference extends SwitchPreference {
    public MicroGSwitchPreference(Context context) { super(context); init(); }
    public MicroGSwitchPreference(Context context, AttributeSet attrs) { super(context, attrs); init(); }
    public MicroGSwitchPreference(Context context, AttributeSet attrs, int defStyleAttr) { super(context, attrs, defStyleAttr); init(); }
    public MicroGSwitchPreference(Context context, AttributeSet attrs, int defStyleAttr, int defStyleRes) { super(context, attrs, defStyleAttr, defStyleRes); init(); }

    private void init() { setPersistent(false); }

    @Override protected void onAttachedToActivity() {
        super.onAttachedToActivity();
        String key = getKey();
        setChecked(MicroGSettingsBridge.getBoolean(getContext(), key, isChecked()));
    }

    @Override protected void onClick() {
        boolean newValue = !isChecked();
        if (!callChangeListener(newValue)) return;
        setChecked(newValue);
        MicroGSettingsBridge.setBoolean(getContext(), getKey(), newValue);
    }
}
