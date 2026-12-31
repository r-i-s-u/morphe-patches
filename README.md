# 🧩 Risu Patches


## ❓ About

This fork is based on Morphe Patches by MorpheApp, which is based on the prior work of [ReVanced](https://github.com/ReVanced).
All modifications made by this fork, along with their dates, can be found in the Git history.

&nbsp;
## 🩹 Patches list

<!-- PATCHES_START -->
> **[v5.0.0](https://github.com/r-i-s-u/morphe-patches/releases/tag/v5.0.0)**&nbsp;&nbsp;•&nbsp;&nbsp;`main`&nbsp;&nbsp;•&nbsp;&nbsp;6 patches total
<details open>
<summary>📦 YouTube Music&nbsp;&nbsp;•&nbsp;&nbsp;2 patches</summary>
<br>

**🎯 Supported versions:**

| 🧪&nbsp;9.51.51 | 🧪&nbsp;9.50.51 | 🧪&nbsp;9.44.56 | 9.40.51 | 9.35.54 | 9.15.51 |
| :---: | :---: | :---: | :---: | :---: | :---: |

| 💊&nbsp;Patch | 📜&nbsp;Description | ⚙️&nbsp;Options |
|----------|----------------|-----------|
| [Embedded GmsCore](#embedded-gmscore) | Embeds MicroG sign-in and push services in patched YouTube Music. |  |
| [MicroG support](#microg-support) | Allows the app to work without root by using a different package name when patched using a GmsCore instead of Google Play Services. |  |

</details>

<details open>
<summary>📦 YouTube&nbsp;&nbsp;•&nbsp;&nbsp;3 patches</summary>
<br>

**🎯 Supported versions:**

| 🧪&nbsp;21.51.370 | 🧪&nbsp;21.50.524 | 🧪&nbsp;21.49.128 | 21.40.166 | 21.35.448 | 21.28.208 | 21.23.492 | 20.26.46 |
| :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: |

| 💊&nbsp;Patch | 📜&nbsp;Description | ⚙️&nbsp;Options |
|----------|----------------|-----------|
| [Embedded GmsCore](#embedded-gmscore) | Embeds MicroG sign-in and push services in patched YouTube. |  |
| [MicroG support](#microg-support) | Allows the app to work without root by using a different package name when patched using a GmsCore instead of Google Play Services. |  |
| [YouTube web sign-in](#youtube-web-sign-in) | Opens an in-app Google web sign-in page when Add account or Sign in is selected, like the official iOS app. The signed-in account is added to Android and used by YouTube. |  |

</details>

<details open>
<summary>🌐 Universal&nbsp;&nbsp;•&nbsp;&nbsp;1 patch</summary>
<br>

| 💊&nbsp;Patch | 📜&nbsp;Description | ⚙️&nbsp;Options |
|----------|----------------|-----------|
| [Clone app](#clone-app) | Changes the app package name to allow installing the same app multiple times. By default ".morphe" is appended to the package name. Each cloned install must use a unique package name. Cloning does not work with all apps and using this patch may cause app crashes or other unexpected behavior. | • Package name<br>• GmsCore vendor id<br>• Update permissions<br>• Update providers |

</details>

<!-- PATCHES_END -->

## Contributing

We currently accept pull requests for fixes/improvements to YouTube and YT Music.
If you have developed patches for other apps, you are encouraged to release your patches in a third party repository.
See the [Patches template](https://github.com/morpheapp/morphe-patches-template) for more information.  

Before opening a pull request, read the [contribution guidelines](CONTRIBUTING.md).

## 📜 License

This fork is licensed under the [GNU General Public License v3.0](LICENSE), with additional conditions under GPLv3 Section 7:

- **Attribution (7b):** Any use of this code, including derivative works, must preserve all original notices and disclaimers.
- **Name & Branding Restrictions (7c & 7e):** Derivative works must use their own distinct branding. The **"Morphe"** name, logos, and trademarks may not be used for the branding or title of derivative works (e.g., names like *"Morphe Plus"*, *"Morphe Expanded"*, or *"Morphe UserXYZ"* are strictly prohibited).

See the [LICENSE](LICENSE) file for full GPLv3 terms and the [NOTICE](NOTICE) file for full conditions of GPLv3 Section 7.
