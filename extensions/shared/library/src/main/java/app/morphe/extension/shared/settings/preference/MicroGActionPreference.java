package app.morphe.extension.shared.settings.preference;

import android.content.Context;
import android.preference.Preference;
import android.util.AttributeSet;

public class MicroGActionPreference extends Preference {
    public MicroGActionPreference(Context context) { super(context); init(); }
    public MicroGActionPreference(Context context, AttributeSet attrs) { super(context, attrs); init(); }
    public MicroGActionPreference(Context context, AttributeSet attrs, int defStyleAttr) { super(context, attrs, defStyleAttr); init(); }
    public MicroGActionPreference(Context context, AttributeSet attrs, int defStyleAttr, int defStyleRes) { super(context, attrs, defStyleAttr, defStyleRes); init(); }

    private void init() { setPersistent(false); }

    @Override protected void onClick() { MicroGSettingsBridge.performClick(getContext(), getKey()); }
}
