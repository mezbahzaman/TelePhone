# TelePhone

TelePhone is a fork of [Linphone Android](https://github.com/BelledonneCommunications/linphone-android) with a complete **Google Pixel / Material 3** interface and the original custom **Google Dialer / Android Telecom calling-account** integration preserved.

Each configured SIP account is published as an Android Telecom calling account, so the stock Google Phone app can offer it next to SIM cards. Calls placed from the Google Phone app with a SIP calling account stay on TelePhone's call screen, while the full SIP softphone feature set (accounts, push, chat, meetings, recording, audio routing and more) remains available.

## Highlights

- **Authentic Material 3 (Material You) design** — Pixel tonal surfaces, pill-shaped controls, Material 3 shapes, motion and edge-to-edge system bars.
- **Google Sans typography** throughout the user interface.
- **Material Symbols Rounded** icon set with 158 redrawn vector icons.
- **Appearance settings** — choose `System`, `Light`, `Dark` or **AMOLED Black**, and enable **Dynamic Color (Material You)** on Android 12+ to follow the system wallpaper palette.
- **Adaptive launcher and splash icon** with monochrome themed-icon support.
- Redesigned main shell, Recents, Contacts, Dialpad, Call / Incoming / Conference screens, Assistant / Login, Settings, chat, meetings and dialogs.
- Direct **Calling accounts** shortcut at the top of Settings.
- Zero changes to SIP / Liblinphone core logic or the custom Telegram/Google Dialer Telecom integration.

## Download

Install the latest signed APK from the [latest GitHub Release](https://github.com/mezbahzaman/TelePhone/releases/latest).

Each release publishes:

- `TelePhone-<tag>.apk` — signed, installable APK
- `SHA256SUMS.txt` — SHA-256 checksum

Verify before installing:

```bash
sha256sum -c SHA256SUMS.txt
```

## Google Dialer / Calling accounts setup

1. Install and launch TelePhone, then configure at least one SIP account and make sure it is registered.
2. Open **Settings → Calling accounts** (also available under **Settings → Calls → Advanced calls settings → Calling accounts**). Grant the Phone account / calling account permission if prompted.
3. Enable each SIP account as a calling account.
4. Open the **Google Phone (Google Dialer)** app → **Settings → Calling accounts**.
5. Select the TelePhone SIP account you want to use and enable it for calls. Choose it as the default calling account if desired.
6. Place a call from Google Dialer using that account. The call stays on TelePhone's in-call screen.

## Screenshots

> Screenshots are added to the `docs/screenshots/` directory and linked here after a release build is captured on a Pixel device or emulator.

| Recents | Dialpad | Calling accounts | Appearance |
| --- | --- | --- | --- |
| _Coming soon_ | _Coming soon_ | _Coming soon_ | _Coming soon_ |

## Appearance settings

Open **Settings → Appearance**:

- **Theme**: `System default`, `Light`, `Dark`, `AMOLED Black`
- **Dynamic Color (Material You)**: available on Android 12 (API 31) and newer. Uses the wallpaper-derived system accent and neutral palettes, including an AMOLED override when AMOLED Black is selected.
- **Automatic dialpad** and layout options.

## Building

All builds run in GitHub Actions (no local SDK required):

- [`.github/workflows/ci.yml`](.github/workflows/ci.yml) compiles the debug APK, runs unit tests and uploads the APK artifact for every push / pull request.
- [`.github/workflows/release.yml`](.github/workflows/release.yml) builds a signed release APK, generates `SHA256SUMS.txt` and publishes a GitHub Release for tags matching `v*.*.*` (or manual `workflow_dispatch`).

To build locally you can still use Gradle with JDK 21 and Android SDK platform `android-37.2`:

```bash
./gradlew assembleDebug
```

Release signing is configured through `keystore.properties` and `bc-android.keystore`, or in CI via `RELEASE_KEYSTORE_BASE64`, `RELEASE_STORE_PASSWORD`, `RELEASE_KEY_PASSWORD` and `RELEASE_KEY_ALIAS` repository secrets. The official TelePhone releases are signed with a stable release key stored in repository Actions secrets, so future versions install as normal updates. Builds signed with a different key (including older releases signed before the key was stored, or local debug builds) require a one-time uninstall before installing.

## Attribution and licenses

TelePhone is based on [Linphone Android](https://github.com/BelledonneCommunications/linphone-android) by Belledonne Communications SARL.

- **TelePhone / Linphone Android application code**: GNU General Public License v3.0 (GPLv3) — see [`LICENSE`](LICENSE). This fork is distributed under the same GPLv3 terms.
- **Linphone SDK**: dual-licensed GPLv3 / proprietary by Belledonne Communications; this fork uses the GPLv3 option.
- **Google Sans** (and Google Sans Text): © Google, licensed under the [SIL Open Font License 1.1](https://github.com/google/fonts/tree/main/ofl/googlesans). Font files are bundled in `app/src/main/res/font/`.
- **Material Symbols Rounded** icons: © Google, licensed under the [Apache License 2.0](https://github.com/google/material-design-icons/blob/master/LICENSE). Icon vectors are bundled under `app/src/main/res/drawable/`.
- **Material Components for Android**, **AndroidX** and other libraries retain their respective Apache 2.0 / project licenses.

## Upstream documentation

- [Linphone website](https://linphone.org)
- [Linphone Android upstream repository](https://github.com/BelledonneCommunications/linphone-android)
- [Linphone public wiki](https://wiki.linphone.org/xwiki/wiki/public/view/Linphone/)
- [CHANGELOG.md](CHANGELOG.md) for upstream change history
