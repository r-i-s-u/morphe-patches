package app.morphe.extension.shared.settings.preference;

import android.content.Context;
import android.preference.Preference;
import android.util.AttributeSet;

public class MicroGInfoPreference extends Preference {
    public MicroGInfoPreference(Context context) { super(context); init(); }
    public MicroGInfoPreference(Context context, AttributeSet attrs) { super(context, attrs); init(); }
    public MicroGInfoPreference(Context context, AttributeSet attrs, int defStyleAttr) { super(context, attrs, defStyleAttr); init(); }
    public MicroGInfoPreference(Context context, AttributeSet attrs, int defStyleAttr, int defStyleRes) { super(context, attrs, defStyleAttr, defStyleRes); init(); }

    private void init() { setPersistent(false); setSelectable(false); }

    @Override protected void onAttachedToActivity() {
        super.onAttachedToActivity();
        // Keep MicroG's rendered information preference without inventing a separate destination.
    }
}
