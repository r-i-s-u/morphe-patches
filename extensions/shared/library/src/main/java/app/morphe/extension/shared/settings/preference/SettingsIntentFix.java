package app.morphe.extension.shared.settings.preference;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

import app.morphe.extension.shared.Logger;

/**
 * Fixes preference intents that still target the original app package after a clone rename.
 *
 * The official Morphe settings patch serializes its preference intents with the package name
 * known to that patch bundle. When "Clone app" comes from the Risu add-on, the manifest is
 * renamed but those preference XML files can still point to the original package, so tapping
 * them throws ActivityNotFoundException. Redirect the component to this app's package when the
 * same activity is declared here.
 */
public final class SettingsIntentFix {
    private SettingsIntentFix() {
    }

    /**
     * Rewrites a preference intent targeting another package to the current app package when
     * the target activity exists in the current package.
     *
     * @param preference The AndroidX or platform Preference instance whose intent to check.
     */
    public static void fixPreferenceIntent(Object preference) {
        if (preference == null) return;

        try {
            Object intentObject = findPreferenceValue(
                    preference, "getIntent", "mIntent", Intent.class);
            if (!(intentObject instanceof Intent)) return;

            Intent intent = (Intent) intentObject;
            ComponentName component = intent.getComponent();
            if (component == null) return;

            String className = component.getClassName();
            if (className == null || className.isEmpty()) return;

            String targetPackage = component.getPackageName();
            if (targetPackage == null || targetPackage.isEmpty()) return;

            Object contextObject = findPreferenceValue(
                    preference, "getContext", "mContext", Context.class);
            if (!(contextObject instanceof Context)) return;

            Context context = (Context) contextObject;
            String currentPackage = context.getPackageName();
            if (currentPackage == null || currentPackage.isEmpty()
                    || currentPackage.equals(targetPackage)) {
                return;
            }

            ComponentName fixedComponent = new ComponentName(currentPackage, className);
            PackageManager packageManager = context.getPackageManager();
            if (packageManager != null) {
                try {
                    packageManager.getActivityInfo(fixedComponent, 0);
                } catch (PackageManager.NameNotFoundException exception) {
                    // The target activity is not part of this app, so leave the intent alone.
                    return;
                }
            }

            intent.setComponent(fixedComponent);
            Logger.printInfo(() -> "Redirected preference intent from "
                    + targetPackage + " to " + currentPackage);
        } catch (Throwable exception) {
            Logger.printException(() -> "fixPreferenceIntent failed", exception);
        }
    }

    private static Object findPreferenceValue(
            Object preference, String getterName, String fieldName, Class<?> valueType) {
        Object value = invokeNoArg(preference, getterName);
        if (valueType.isInstance(value)) return value;

        value = findFieldValue(preference, fieldName, valueType);
        if (valueType.isInstance(value)) return value;

        return findFieldValueByType(preference, valueType);
    }

    private static Object invokeNoArg(Object target, String methodName) {
        try {
            Method method = target.getClass().getMethod(methodName);
            return method.invoke(target);
        } catch (ReflectiveOperationException | RuntimeException exception) {
            // Fall back to reading the field directly.
            return null;
        }
    }

    private static Object findFieldValue(
            Object target, String fieldName, Class<?> valueType) {
        for (Class<?> type = target.getClass(); type != null; type = type.getSuperclass()) {
            try {
                Field field = type.getDeclaredField(fieldName);
                if (Modifier.isStatic(field.getModifiers())) return null;

                field.setAccessible(true);
                Object value = field.get(target);
                if (valueType.isInstance(value)) return value;
            } catch (NoSuchFieldException ignored) {
                // Search the superclass.
            } catch (ReflectiveOperationException | RuntimeException ignored) {
                // Try the next superclass.
            }
        }
        return null;
    }

    private static Object findFieldValueByType(Object target, Class<?> valueType) {
        for (Class<?> type = target.getClass(); type != null; type = type.getSuperclass()) {
            for (Field field : type.getDeclaredFields()) {
                try {
                    if (Modifier.isStatic(field.getModifiers())) continue;

                    field.setAccessible(true);
                    Object value = field.get(target);
                    if (valueType.isInstance(value)) return value;
                } catch (ReflectiveOperationException | RuntimeException ignored) {
                    // Try the next field.
                }
            }
        }
        return null;
    }
}
