/*
 * Loads the MicroG resource table and resource files embedded in the host application.
 */

package app.morphe.extension.shared.gms;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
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
 * The patch bundles only resources.arsc and its referenced res/ and assets/ files; it does not
 * install or copy a second APK into the patched application.
 */
public class EmbeddedMicroGResources extends ContentProvider {
    private static final String RESOURCE_ASSET_ROOT = "morphe/microg-resources/";
    private static final String RESOURCE_DIRECTORY = "morphe-microg-resources-" + Process.myPid();
    private static final String RESOURCE_DIRECTORY_INDEX = "morphe/microg-resources/index.txt";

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
        final File resourceDirectory = copyResourcesToCache(context);
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            // ResourcesLoader is public only from API 30. Build a resource-only archive from the
            // files already packaged in the host app; it contains no manifest or DEX.
            final File resourceArchive = createResourceArchive(context, resourceDirectory);
            final Object assetManager = context.getResources().getAssets();
            final Method addAssetPath = assetManager.getClass().getMethod("addAssetPath", String.class);
            final Object cookie = addAssetPath.invoke(assetManager, resourceArchive.getAbsolutePath());
            if (!(cookie instanceof Integer) || (Integer) cookie == 0) {
                throw new IOException("Could not attach MicroG resources to AssetManager");
            }
            runtimeResourcesProvider = assetManager;
            return;
        }

        final Class<?> providerClass = Class.forName("android.content.res.loader.ResourcesProvider");
        final Class<?> loaderClass = Class.forName("android.content.res.loader.ResourcesLoader");
        final Method loadFromDirectory = providerClass.getMethod(
                "loadFromDirectory", String.class, Class.forName("android.content.res.loader.AssetsProvider"));
        final Object provider = loadFromDirectory.invoke(null, resourceDirectory.getAbsolutePath(), null);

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
    private static File copyResourcesToCache(@NonNull Context context) throws IOException {
        final File destination = new File(context.getCodeCacheDir(), RESOURCE_DIRECTORY);
        final File marker = new File(destination, "resources.arsc");
        if (marker.isFile()) return destination;

        final File temporary = new File(context.getCodeCacheDir(), RESOURCE_DIRECTORY + "." + Process.myPid() + ".tmp");
        deleteRecursively(temporary);
        if (!temporary.mkdirs()) throw new IOException("Could not create MicroG resource directory");

        try (java.io.BufferedReader index = new java.io.BufferedReader(
                new java.io.InputStreamReader(context.getAssets().open(RESOURCE_DIRECTORY_INDEX), java.nio.charset.StandardCharsets.UTF_8))) {
            String name;
            while ((name = index.readLine()) != null) {
                if (name.isEmpty() || name.startsWith("/") || name.contains("..")) {
                    throw new IOException("Invalid path in MicroG resource index: " + name);
                }
                final File outputFile = new File(temporary, name);
                final String root = temporary.getCanonicalPath() + File.separator;
                if (!outputFile.getCanonicalPath().startsWith(root)) {
                    throw new IOException("Invalid path in MicroG resource pack: " + name);
                }
                final File parent = outputFile.getParentFile();
                if (parent != null && !parent.mkdirs() && !parent.isDirectory()) throw new IOException("Could not create " + parent);
                try (InputStream input = context.getAssets().open(RESOURCE_ASSET_ROOT + name);
                     FileOutputStream output = new FileOutputStream(outputFile)) {
                    final byte[] buffer = new byte[32 * 1024];
                    int count;
                    while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
                }
            }
        }

        if (!new File(temporary, "resources.arsc").isFile()) {
            deleteRecursively(temporary);
            throw new IOException("MicroG resources do not contain resources.arsc");
        }
        deleteRecursively(destination);
        if (!temporary.renameTo(destination)) {
            deleteRecursively(temporary);
            throw new IOException("Could not stage embedded MicroG resources");
        }
        return destination;
    }

    @NonNull
    private static File createResourceArchive(@NonNull Context context, @NonNull File resourceDirectory) throws IOException {
        final File archive = new File(context.getCodeCacheDir(), "morphe-microg-resources-" + Process.myPid() + ".zip");
        try (java.io.FileOutputStream fileOutput = new java.io.FileOutputStream(archive);
             java.util.zip.ZipOutputStream zip = new java.util.zip.ZipOutputStream(fileOutput)) {
            addFilesToArchive(resourceDirectory, resourceDirectory, zip);
        }
        return archive;
    }

    private static void addFilesToArchive(@NonNull File root, @NonNull File file,
            @NonNull java.util.zip.ZipOutputStream zip) throws IOException {
        final File[] children = file.listFiles();
        if (children == null) return;
        for (File child : children) {
            if (child.isDirectory()) {
                addFilesToArchive(root, child, zip);
            } else {
                final String name = root.toURI().relativize(child.toURI()).getPath();
                zip.putNextEntry(new java.util.zip.ZipEntry(name));
                try (InputStream input = new java.io.FileInputStream(child)) {
                    final byte[] buffer = new byte[32 * 1024];
                    int count;
                    while ((count = input.read(buffer)) != -1) zip.write(buffer, 0, count);
                }
                zip.closeEntry();
            }
        }
    }

    private static void deleteRecursively(@NonNull File file) {
        final File[] children = file.listFiles();
        if (children != null) for (File child : children) deleteRecursively(child);
        file.delete();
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
