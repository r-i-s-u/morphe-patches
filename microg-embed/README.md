# `microg-embed`

Standalone full-APK merger for embedding app.rixhu MicroG into an already patched YouTube APK.

This is **not yet a Morphe `.mpp` patch**: current Morphe `PatchDefinition.extendWith()` merges only DEX, and its resource pipeline cannot remap a second independent `resources.arsc` package. This tool performs the additional raw APK merge.

## Inputs

1. `base.apk` — YouTube patched with web sign-in + GmsCore, using **`app.rixhu`** as the GMS vendor namespace.
2. `microg.apk` — MicroG `play-services-core` built as **`app.rixhu.android.gms`** (source base package `app.rixhu`, not `app.revanced`).
3. `output.apk` — new output; originals are not modified.

## Run

Compile `MicroGEmbedder.java` with ARSCLib + smali-dexlib2, then:

```text
java MicroGEmbedder base.apk microg.apk output.apk
```

The merger currently handles:

- all MicroG `classes*.dex`, plus rewriting numeric resource IDs, `R` field values, generated `CONST` values, and `CONST_STRING` namespace references `app.revanced` → `app.rixhu`;
- MicroG `resources.arsc` package remap `0x7f` → `0x02`, internal resource references, and `STRING` resource-file paths;
- base + MicroG resource file merging; 198-style conflicts are handled by renaming conflicting MicroG `res/` files and updating table paths;
- binary XML resource-reference remapping, attribute-name ID remapping, conflicting XML resource files, layouts, drawables, strings, colors, and other `res/` files;
- `AndroidManifest.xml` component injection (activities, services, providers, receivers, permissions, provider registration, etc.) with MicroG numeric resource references remapped; `app.revanced` namespace strings are renamed `app.rixhu`;
- native libraries and assets not already present; base files are retained; conflicting `res/` names are renamed only for MicroG;
- `refreshFull()`, `refresh()`, `refreshManifest()` before writing output.

## Verified locally

On a patched YouTube + app.rixhu MicroG test APK, output parses with `aapt2`, has two resource packages (`app...id=7f`, `app.rixhu.android.gms id=02`), contains `org.microg.gms.auth.login.LoginActivity`, `GoogleLoginService`, `GServicesProvider`, `AccountContentProvider`, `login_assistant`, other MicroG layouts, drawables, strings, `libconscrypt_gmscore_jni.so`, and no active `app.revanced` references in the checked DEX/manifest/resource outputs. All input MicroG DEX files are included.

**Not verified:** installation + runtime test; DEX duplicate-class/shared-library conflicts; `CONST_STRING_JUMBO`; full annotation remapping; application-attribute merging; provider authority conflict merging; Android platform signature conflicts; already-existing `app.revanced` namespace in every possible input.

## Namespace in Morphe

`GMS_CORE_VENDOR_GROUP_ID` is `app.rixhu`, and hard-coded MicroG package names are `app.rixhu...`.
