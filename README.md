# TelePhone

TelePhone is a fork of [Linphone Android](https://github.com/BelledonneCommunications/linphone-android) that keeps the familiar default Linphone interface while adding a tighter **Google Dialer / Android Telecom calling-account** integration.

Each configured SIP account is published as an Android Telecom calling account, so the stock Google Phone app can offer it next to SIM cards. Calls placed from the Google Phone app with a SIP calling account stay on the stock dialer call UI, while the full SIP softphone feature set (accounts, push, chat, meetings, recording, audio routing and more) remains available.

## Highlights

- **Default Linphone look and feel** — the upstream Linphone layouts, colours, typography and icons are preserved.
- **No custom splash screen** — the app opens straight into the main interface.
- **Modern centered launcher icon** — a color-bleeding gradient adaptive icon with a centered phone glyph, safe-zone spacing, a dedicated monochrome themed icon, and matching calling-account icon.
- **Theme colours in User interface settings** — choose Orange, Gray, Blue, Red, Terracotta, Lavender, Honey, Burgundy, Mint, Coral, Plum, Titanium or Mineral Blue, alongside the System / Light / Dark theme selector.
- **Cleaner Google Dialer calling account** — shows only the SIP account display name and the TelePhone app icon, without exposing the SIP address in the calling-account picker.
- **Telecom integration improvements** — keeps the calling-account icon and label consistent, avoids SIP URI leakage in calling-account labels, and preserves the existing outgoing/incoming call and call-redirection behaviour.
- **Gradle/CI release pipeline** — debug CI builds plus signed GitHub Releases with checksums.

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

1. Install and launch TelePhone, then configure at least one SIP account and make sure it is registered. Set a display name on the account if you want a friendly name in the dialer.
2. Open **Settings → Calls → Advanced calls settings → Calling accounts** (or the system calling-accounts screen shown there).
3. Enable each SIP account as a calling account.
4. Open the **Google Phone (Google Dialer)** app → **Settings → Calling accounts**.
5. Select the TelePhone SIP account and enable it for calls. Choose it as the default calling account if desired.
6. Place a call from Google Dialer using that account. The call stays on the Google Dialer call UI.

The calling-account entry in Google Dialer shows the account display name and the TelePhone app icon only; the SIP address is no longer displayed there.

## Appearance / User interface settings

Open **Settings → User interface**:

- **Theme**: Auto, Light theme, Dark theme.
- **Main color**: Orange (default), Gray, Blue, Red, Terracotta, Lavender, Honey, Burgundy, Mint, Coral, Plum, Titanium, Mineral Blue.
- **Automatically open dialpad** and the other default Linphone UI options.

## Screenshots

> Screenshots are added to the `docs/screenshots/` directory and linked here after a release build is captured on a device or emulator.

| Recents | Dialpad | Calling accounts | User interface |
| --- | --- | --- | --- |
| _Coming soon_ | _Coming soon_ | _Coming soon_ | _Coming soon_ |

## Building

All builds run in GitHub Actions (no local SDK required):

- [`.github/workflows/ci.yml`](.github/workflows/ci.yml) compiles the debug APK, runs unit tests and uploads the APK artifact for every push / pull request.
- [`.github/workflows/release.yml`](.github/workflows/release.yml) builds a signed release APK, generates `SHA256SUMS.txt` and publishes a GitHub Release for tags matching `v*.*.*` (or manual `workflow_dispatch`).

To build locally you can still use Gradle with JDK 21 and Android SDK platform `android-37.2`:

```bash
./gradlew assembleDebug
```

Release signing is configured through `keystore.properties` and `bc-android.keystore`, or in CI via `RELEASE_KEYSTORE_BASE64`, `RELEASE_STORE_PASSWORD`, `RELEASE_KEY_PASSWORD` and `RELEASE_KEY_ALIAS` repository secrets. Official TelePhone releases are signed with a stable release key stored in repository Actions secrets, so releases from `v6.3.0.2` onward install as normal updates. Older releases signed with a temporary key require a one-time uninstall before installing.

## Attribution and licenses

TelePhone is based on [Linphone Android](https://github.com/BelledonneCommunications/linphone-android) by Belledonne Communications SARL.

- **TelePhone / Linphone Android application code**: GNU General Public License v3.0 (GPLv3) — see [`LICENSE`](LICENSE). This fork is distributed under the same GPLv3 terms.
- **Linphone SDK**: dual-licensed GPLv3 / proprietary by Belledonne Communications; this fork uses the GPLv3 option.
- **Noto Sans**: licensed under the [SIL Open Font License 1.1](https://github.com/google/fonts/tree/main/ofl/notosans). The upstream Linphone font assets are preserved.
- **Material Components for Android**, **AndroidX** and other libraries retain their respective Apache 2.0 / project licenses.
- The TelePhone launcher icon and calling-account icon are original vector assets created for this fork.

## Upstream documentation

- [Linphone website](https://linphone.org)
- [Linphone Android upstream repository](https://github.com/BelledonneCommunications/linphone-android)
- [Linphone public wiki](https://wiki.linphone.org/xwiki/wiki/public/view/Linphone/)
- [CHANGELOG.md](CHANGELOG.md) for upstream change history
