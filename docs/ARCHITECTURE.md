# ARRGH: architecture and developer guide

Technical document for the app (updated for 0.38.2, 2026-12-29). An Italian version is in [ARCHITETTURA.md](ARCHITETTURA.md).

## 1. What it is
An Android app (Kotlin, Jetpack Compose, Material 3) that acts as a control panel for the services the user already runs at home: Sonarr, Radarr, Prowlarr, Seerr, Tautulli and the download clients Transmission, qBittorrent, Deluge, SABnzbd and NZBGet. Public name **ARRGH** ("ARRGH Remains Gloriously Homemade"), developer **The Pirate Studio**, contact support@arrgh.app, website arrgh.app, license **GPL-3.0**, one-time paid app on Google Play.

Non-negotiable principles:
- **On-device only**: no developer server, no account, no telemetry, no ads, no third-party SDK that uses the network. The app only talks to the addresses the user configures (plus cover art from TMDB/TVDB, downloaded directly).
- **Secrets are always encrypted** (Android Keystore + AES-GCM), system backup is disabled, screens are protected (`FLAG_SECURE`).
- **HTTPS**; plain HTTP only with explicit per-service consent and only towards the local network.
- The app declares only `INTERNET` and `POST_NOTIFICATIONS` (requested only when notifications are turned on); libraries add other technical ones (biometrics, network state, boot, foreground services). No location, camera or files.

## 2. Technical facts
| | |
|---|---|
| Namespace | `dev.arrgh.app` (Kotlin package) |
| applicationId | `app.arrgh.android` (**never change it**: it is the published one) |
| minSdk / target / compile | 31 / 36 / 36 |
| Toolchain | JDK 17, Gradle 8.10.2, Compose BOM 2025.05.01, Kotlin with the Compose plugin |
| Dependencies | OkHttp 4.12, Coil 2.7 (images), WorkManager 2.10, androidx.biometric, zxing-core (only to *draw* the backup QR code) |
| Release | minified (R8) with resource shrinking; signing from environment variables (`ARRGH_KEYSTORE`, `ARRGH_KS_PASS`) |

## 3. Code layout (`app/src/main/kotlin/dev/arrgh/app/`)
```
MainActivity.kt        Single activity (singleTop); handles magnet:, .torrent and arrgh://import intents
I18n.kt                ArrghApplication + tr(@StringRes, args) + appLocale()
data/
  Profile.kt           ServiceType, Profile (one configured service), CfToken, Vault (profiles + tokens)
  SecureStore.kt       Vault encryption with the Keystore, biometric/PIN lock
  Backup.kt            encrypted backup (PBKDF2 600k + AES-256-GCM), "ARRGH1." format
net/
  Http.kt              the single place that builds a service's OkHttp client; describeError()
  Tls.kt, LocalNet.kt  certificate modes (system / pinned / own CA); local-network detection
  LanRoute.kt, Wol.kt  home address with fallback; Wake-on-LAN
  ArrClient.kt         Sonarr/Radarr base (API v3): get/send, queue, releases, health
  RadarrClient.kt, SonarrClient.kt, TautulliClient.kt, TransmissionClient.kt
  DownloadClients.kt   qBittorrent, SABnzbd, NZBGet, Deluge + shared DlItem/DlState
  Extras.kt            ProwlarrClient and SeerrClient
  CoverMatch.kt        matches a torrent name to cover art by querying Radarr/Sonarr
  Services.kt          Services.test(profile): "Test connection"
  Demo.kt              demo mode (see §10)
notify/Notify.kt       local notifications (WorkManager) + NotifyVault
widget/                snapshot Home widget (ArrghWidget, WidgetSnapshot)
ui/                    Compose screens (see §6); components/ = reusable blocks; theme/ = colors, shapes, typography
```

## 4. Services and clients
`ServiceType` lists the types; each type has a client in `net/`. `Profile.apiKey` says whether the "secret" field is an API key (Sonarr, Radarr, Tautulli, SABnzbd, Prowlarr, Seerr) or a password (with `user` for Transmission, qBittorrent, NZBGet). The API key goes in a header (`X-Api-Key`), never in the URL; the only exception is SABnzbd, which wants it in the POST body.

| Type | Client | API | Notes |
|---|---|---|---|
| Sonarr / Radarr | `SonarrClient` / `RadarrClient` on `ArrClient` | v3 | Covers go through `/api/v3/mediacover/<id>/poster.jpg` (the old `/MediaCover/` answers 302 to the login page) |
| Prowlarr | `ProwlarrClient` | v1 | Search across indexers and send to the download client configured in Prowlarr |
| Seerr | `SeerrClient` | v1 | Requests (approve/decline), discover, search, title page |
| Tautulli | `TautulliClient` | `?cmd=` | Accepts `X-Api-Key`; sessions, history, users, statistics, libraries |
| Transmission | `TransmissionClient` | RPC | Handshake with `X-Transmission-Session-Id` |
| qBittorrent, Deluge, SABnzbd, NZBGet | `DownloadClients.kt` | various | All produce `DlItem` with a shared `DlState` |

`Hub` (ui/Hub.kt) is the shared state: **one round of requests every 5 seconds** for all download clients, plus a reachability check for the other services every minute. It feeds the Helm (top pill), the Activity list and the Dashboard.

## 5. Security and networking
- **Vault** (`Profile.kt` → JSON `{"v":2,"profiles":[...],"tokens":[...]}`), encrypted in `SecureStore` with a non-exportable Keystore key.
  - Lock on (default): key tied to biometric/PIN unlock, usable for 120 s (`AUTH_WINDOW_S`); the app relocks after 30 s in the background (`RELOCK_MS`). Reads/writes outside the window throw `UserNotAuthenticatedException` and the UI asks to unlock.
  - Lock off (user's choice): key without unlock requirement.
  - Old vaults must stay readable: every schema change has a compatibility test (`CoreTest`).
- **`Http.client(profile)`** is the only way to get an OkHttp client:
  - first interceptor: demo mode (§10); then home/main address choice (`LanRoute`) and decoration with the service's headers and Cloudflare Access tokens;
  - `followRedirects(false)`: a redirect to a login page is never followed;
  - timeouts: 8 s connect, 20 s read (interactive release search uses a client with a longer timeout);
  - plain HTTP is allowed only if the service has `allowHttp` **and** `LocalNet.isLocalHost(host)` (RFC1918, loopback, link-local, ULA, CGNAT/Tailscale; names are resolved too). The manifest allows cleartext system-wide, **the limit lives in the code**.
  - `describeError()` turns network exceptions into clear sentences (unknown host, connection refused, timeout, TLS, non-JSON reply = a proxy's HTML page).
- **Certificates** per service (`Tls.kt`): *System* (the phone's CAs), *Pinned* (SHA-256 of the server's leaf certificate, trust on first use; only the first certificate of the chain may match the pin; host name not verified), *Own CA* (imported PEM as the only root; suited to internal CAs that renew the certificate).
- **Custom headers** and **Cloudflare Access** (service tokens shared between services, `CfToken`; `cfTokenId` takes precedence over headers of the same name).
- **Backup** (`Backup.kt`): password → PBKDF2-HMAC-SHA256 with 600,000 iterations → AES-256-GCM, authenticated header (AAD). Text format `ARRGH1.` + base64url. Shareable as a file, an `arrgh://import#…` link or a QR code (drawn with zxing; the app has no camera access). Demo services never enter the backup.
- **What stays on disk unencrypted** (and why): UI preferences (`ui`: sorting, filters, favorite folders, cover matches) and the widget snapshot (`widget_snapshot`: only the chosen numbers, never credentials). With notifications on there is a **second copy of the credentials** (`notify_vault`) encrypted with a Keystore key that is *not* tied to unlock, because background work cannot ask for biometrics; it is deleted when notifications are turned off.
- **Incoming intents**: `magnet:` and `.torrent` never add anything on their own (a confirmation dialog after unlock; only towards download clients). `arrgh://import` only opens the password prompt.

## 6. User interface
Pure Compose, a single Activity. Navigation in `ui/ArrghApp.kt`:
- Bottom bar, 4 tabs: **Dashboard** (0), **Downloads** (1), **Library** (2: Radarr/Sonarr, sub-tabs), **Explore** (3: *Discover* with Seerr/Tautulli, *Releases* with Prowlarr, *Requests* with Seerr).
- Outside the bar: **Settings** (4) and **Plex/Tautulli** (5, from the Dashboard or the ship's log).
- At the top the **Helm** (live bandwidth; tap = speed limits; hamburger = the **ship's log**, the drawer with services by group and their status).
- From the main screen a **second Back within 2 s** is needed to exit (toast); other `BackHandler`s take precedence.
- Full-screen detail windows = `FullScreenDialog` (flags `LAYOUT_IN_SCREEN|NO_LIMITS` + `safeDrawing` padding): inset and scroll bugs were only found by testing on an **emulator**, not with Robolectric.

Theme (`ui/theme/`): three styles (**Night**, the default, with a tint per service; **Black Flag**, black and gold `#FFC93C`; **Colors from wallpaper**, Material You), system light/dark, system font. Spacing only from `Space`, radii from `AppShapes`/`Radii`. Status colors are always paired with text or a dot (never color alone).

Icon: two `activity-alias`es (`.IconDefault` with the skull, enabled; `.IconPlain` without the skull, disabled). `ui/AppIcon.kt` enables the new one and then disables the old one with `PackageManager.setComponentEnabledSetting(DONT_KILL_APP)`; on Android 16 the switch closes the app anyway (the note in Settings says so).

## 7. Local notifications (`notify/Notify.kt`)
No push server. `WorkManager` runs a periodic job (~15 min, Android's minimum, batched by the system) that queries the user's services and compares with the saved state (`notify_state`). Three kinds (`NotifyKind`): finished downloads, new arrivals, requests to approve. **Off by default**; the first run after turning on is the baseline and does not notify. Demo services are excluded.

## 8. Widget (`widget/`)
Tile-based, resizable. It holds no credentials and does not use the network: it shows a text snapshot the app writes while unlocked (`WidgetSnapshot`), with only the entries chosen in Settings → Widget. If the lock is on and the app is not opened, the widget stays at its last update (with the time). Demo services are excluded.

## 9. Translations (Italian + English)
- The code's default language is **Italian** (`res/values/strings.xml`); English is in `res/values-en/strings.xml`. Per-app language selection through `locales_config`.
- Outside composition use `tr(R.string.x, args)` (it uses the application context); inside, `stringResource`. Dates and numbers with `appLocale()`.
- Key naming: `s_*` (extracted sentences), `t_*_<hash>` (auto-extracted), `n_*`, `z_*`, `d_*` (demo/feedback), `x_*` (states and labels), `g_*` (first-run guide), `i_*` (icon). Any clear name is fine for new keys.
- **Every new text goes in both files.** Check: `python3 tools/check-i18n.py` (same keys and same `%1$s`/`%2$d` placeholders; `app_name` only in IT is intended).
- In unit tests `TestI18n.install()` provides strings without an Android context.
- Never leave Italian literals in the code: with the UI in English they show up in Italian. Comparing translated strings (e.g. tab names) is a bug waiting to happen: compare using the same `tr()`.

## 10. Demo mode (`net/Demo.kt`)
Meant for people who want to try the app without servers. **Settings → "Try with sample data"** (visible only with an empty vault) adds six `Demo · …` services (Transmission, Radarr, Sonarr, Seerr, Tautulli, Prowlarr).
- The first interceptor of `Http.client` recognizes the host `demo.arrgh.invalid` and answers with embedded JSON: **no network**. Path prefixes: `/t/` Transmission, `/r/` Radarr, `/s/` Sonarr, `/se/` Seerr, `/ta/` Tautulli, `/p/` Prowlarr. Writes (method ≠ GET) answer `{}` and change nothing; an unknown path = 404.
- Made-up data (fantasy titles, Linux ISOs for downloads), no cover art (no network). The data is built to give consistent numbers across Dashboard, Downloads and Library.
- `Demo.withoutDemo(vault)` is applied to notifications, widget and backup: the demo never ends up there. It is removed with "Remove sample services".
- To add an endpoint to the demo: extend the right branch of `Demo.kt` **and** the test in `DemoTest`.

## 11. Tests
`gradle :app:testDebugUnitTest` (98 tests, plain JVM with test `org.json`, MockWebServer and okhttp-tls; no emulator):
- `CoreTest`: client protocols against MockWebServer (Transmission, Sonarr, Radarr, Tautulli, release/grab, magnet), vault and old format, Cloudflare tokens, TLS (pinned certificate/CA). `PolishTest`: error messages, redirect to login, service status and retries, titles, times, covers. `DemoTest`: the real clients against the demo, ignored writes, demo kept out of backups. The other parts (qBittorrent, backup, notifications…) have tests spread across the files listed in the Gradle report.
- `DelugeLiveTest` only runs with `-Pdeluge.url=… -Pdeluge.hash=…` against a real Deluge.
- **Design previews** (`-Ppreviews`, Robolectric with native graphics): they write PNGs into `design-previews/` (git-ignored), including `StoreShotsTest` and `StoreIconTest`, which generate the store images. They do not catch window/inset bugs: for those an emulator is needed.
- Development rules: no write test against real services (only MockWebServer and real GETs); always show services' 400 errors (`Http.arrErrors`).

## 12. Build and release
```
# JAVA_HOME (JDK 17), ANDROID_HOME (SDK 36) and Gradle 8.10.2 on PATH
gradle --no-daemon -q :app:assembleDebug :app:testDebugUnitTest
```
Signed release: `ARRGH_KEYSTORE=<file.jks> ARRGH_KS_PASS=<password> gradle :app:bundleRelease :app:assembleRelease` (without the two variables the release stays unsigned). The `.jks` file is not in the repository. Raise `versionCode` (an increasing integer, never reused) and `versionName` in `app/build.gradle.kts` for every Play upload. SHA-256 fingerprint of the upload certificate: `F0:7B:CA:7B:55:06:56:3D:76:02:7B:2B:7C:DE:C6:23:99:39:54:46:59:2B:BC:C0:B5:FF:83:5B:28:E8:2D:E1` (with Play App Signing this is only the *upload* key, recoverable from the Play Console).

## 13. How to add a new service type (checklist)
1. `data/Profile.kt`: new value in `ServiceType` (`key`, label); decide `apiKey`/`usesUser`/`isDownloadClient`.
2. `net/`: a new client (use `Http.client(profile)`; API key in a header; errors with `ApiException` and translated messages), plus `Services.test()` with a `status()`.
3. If it is a download client: produce `DlItem` and wire it into `Hub`/Activity.
4. UI: an entry in the ship's log (`GROUPS` in `Drawer.kt`), a screen, an icon in `serviceIcon()` (`SettingsScreen.kt`), a tint in `ServiceTint` (`theme/Color.kt`), a default port in `defaultPort()` (`SettingsScreen.kt`, hint in the service form).
5. Demo: data in `Demo.kt` + test in `DemoTest`; update the list in the `d_demo_nota` note.
6. IT+EN strings, `check-i18n.py`.
7. MockWebServer tests (response shapes verified against real GETs).
8. **Public documents**: privacy policy (`docs/PRIVACY*.md`, `site/privacy/`), Data safety notes (`docs/PLAY-DATASAFETY.md`), the "not affiliated" trademark list in the store listing, the store description. If the service goes through a third-party server (e.g. a cloud account), the sentence "it only talks to the servers you configure" is no longer true and must be rewritten everywhere.

## 14. Known limitations
- Cover art comes from TMDB/TVDB directly (the phone's IP is visible to those services: stated in the privacy policy).
- The widget does not update while the app is locked and closed (a security choice).
- The 120 s unlock window: a save after it expires asks to unlock again.
- If a service's home address is plain HTTP (explicitly allowed by the user), on a foreign Wi-Fi a different host with the same private IP could receive the credentials; HTTPS with certificate checks does not have this problem.
- Layout bugs with 150%+ fonts and large or landscape screens have not been verified systematically (planned).
