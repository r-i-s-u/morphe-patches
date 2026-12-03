/*
 * Experimental support for loading the embedded MicroG resource package.
 */

package app.morphe.extension.shared.gms;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.ParcelFileDescriptor;
import android.os.Process;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Array;
import java.lang.reflect.Method;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import app.morphe.extension.shared.Logger;

/**
 * Loads MicroG's resource table before any embedded authenticator or GMS component is started.
 * The runtime APK is bundled by the embedded GmsCore patch at assets/morphe/microg-runtime.apk.
 */
public class EmbeddedMicroGResources extends ContentProvider {
    private static final String RUNTIME_ASSET = "morphe/microg-runtime.apk";
    private static final String RUNTIME_FILE = "morphe-runtime.apk";

    // ResourcesLoader holds native resources. Keep both objects alive for the process lifetime.
    @Nullable
    private static volatile Object runtimeResourcesProvider;
    @Nullable
    private static volatile Object runtimeResourcesLoader;

    @Override
    public boolean onCreate() {
        final Context context = getContext();
        if (context == null) return false;

        try {
            loadRuntimeResources(context);
            return true;
        } catch (Exception exception) {
            Logger.printException(() -> "Could not load embedded MicroG resources", exception);
            return false;
        }
    }

    private static void loadRuntimeResources(@NonNull Context context) throws Exception {
        final File runtimeApk = copyRuntimeAsset(context);
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            // ResourcesLoader is public only from API 30. On older Android versions use the
            // same AssetManager path mechanism used by resource overlay loaders.
            final Object assetManager = context.getResources().getAssets();
            final Method addAssetPath = assetManager.getClass().getMethod("addAssetPath", String.class);
            final Object cookie = addAssetPath.invoke(assetManager, runtimeApk.getAbsolutePath());
            if (!(cookie instanceof Integer) || (Integer) cookie == 0) {
                throw new IOException("Could not attach embedded MicroG resources to AssetManager");
            }
            runtimeResourcesProvider = assetManager;
            return;
        }

        final Class<?> providerClass = Class.forName("android.content.res.loader.ResourcesProvider");
        final Class<?> loaderClass = Class.forName("android.content.res.loader.ResourcesLoader");

        final Object provider;
        try (ParcelFileDescriptor descriptor = ParcelFileDescriptor.open(
                runtimeApk, ParcelFileDescriptor.MODE_READ_ONLY)) {
            final Method loadFromApk = providerClass.getMethod("loadFromApk", ParcelFileDescriptor.class);
            provider = loadFromApk.invoke(null, descriptor);
        }

        final Object loader = loaderClass.getConstructor().newInstance();
        loaderClass.getMethod("addProvider", providerClass).invoke(loader, provider);

        final Object loaders = Array.newInstance(loaderClass, 1);
        Array.set(loaders, 0, loader);
        context.getResources().getClass()
                .getMethod("addLoaders", loaders.getClass())
                .invoke(context.getResources(), loaders);

        runtimeResourcesProvider = provider;
        runtimeResourcesLoader = loader;
    }

    @NonNull
    private static File copyRuntimeAsset(@NonNull Context context) throws IOException {
        final File target = new File(context.getCodeCacheDir(), RUNTIME_FILE);
        // The UI, persistent, and main processes can start at the same time. Give each
        // process its own temporary file so concurrent initialization cannot interleave APK data.
        final File temporary = new File(context.getCodeCacheDir(), RUNTIME_FILE + "." + Process.myPid() + ".tmp");

        try (InputStream input = context.getAssets().open(RUNTIME_ASSET);
             FileOutputStream output = new FileOutputStream(temporary)) {
            final byte[] buffer = new byte[32 * 1024];
            int count;
            while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
            output.getFD().sync();
        }

        if (!temporary.renameTo(target)) {
            temporary.delete();
            throw new IOException("Could not install embedded MicroG resource package");
        }
        return target;
    }

    @Nullable @Override public Cursor query(@NonNull Uri uri, @Nullable String[] projection,
            @Nullable String selection, @Nullable String[] selectionArgs, @Nullable String sortOrder) {
        throw new UnsupportedOperationException("Embedded MicroG resource provider has no data");
    }

    @Nullable @Override public String getType(@NonNull Uri uri) { return null; }

    @Nullable @Override public Uri insert(@NonNull Uri uri, @Nullable ContentValues values) {
        throw new UnsupportedOperationException("Embedded MicroG resource provider has no data");
    }

    @Override public int delete(@NonNull Uri uri, @Nullable String selection,
            @Nullable String[] selectionArgs) {
        throw new UnsupportedOperationException("Embedded MicroG resource provider has no data");
    }

    @Override public int update(@NonNull Uri uri, @Nullable ContentValues values,
            @Nullable String selection, @Nullable String[] selectionArgs) {
        throw new UnsupportedOperationException("Embedded MicroG resource provider has no data");
    }
}
