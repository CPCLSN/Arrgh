# ARRGH

### [▶ Get ARRGH on Google Play](https://play.google.com/store/apps/details?id=app.arrgh.android)

**An Android remote control for the services of your home media server.** It talks **only to your own servers**: no account, no cloud, no relay, no analytics, no telemetry.

*ARRGH = ARRGH Remains Gloriously Homemade.* · Developer: The Pirate Studio · <support@arrgh.app> · [arrgh.app](https://arrgh.app)
Package `app.arrgh.android` · [Google Play](https://play.google.com/store/apps/details?id=app.arrgh.android) (paid, one-time, no ads) · License **GPL-3.0** ([LICENSE](LICENSE), [NOTICE](NOTICE))

[Leggi in italiano](README.it.md)

ARRGH is a control panel for software you already run. It contains no server, indexer, downloader or content, and it is not affiliated with any of the projects it connects to. Sonarr, Radarr, Prowlarr, Seerr, Tautulli, Plex, Transmission, qBittorrent, Deluge, SABnzbd and NZBGet are trademarks of their respective owners.

<p align="center">
  <img src="docs/img/dashboard.png" width="23%" alt="Dashboard">
  <img src="docs/img/downloads.png" width="23%" alt="Downloads">
  <img src="docs/img/library.png" width="23%" alt="Library">
  <img src="docs/img/explore.png" width="23%" alt="Explore">
</p>
<p align="center"><sub>Screenshots from the built-in demo mode: all titles and data are made up.</sub></p>

## What it does
- **Dashboard**: what just arrived, what is downloading, free disk space and the health of each service.
- **Downloads**: live list from Transmission, qBittorrent, Deluge, SABnzbd or NZBGet, with cover art matched through Radarr/Sonarr, pause/resume, speed limits, and adding a magnet link or `.torrent` from the Android share sheet.
- **Library**: Radarr and Sonarr browsing with filters, calendar and manual release search.
- **Explore**: Seerr discovery and requests (approve or decline), Prowlarr search, Tautulli (Plex) statistics.
- **Several servers at once**, with a LAN address and a remote fallback, Wake-on-LAN, custom HTTP headers and Cloudflare Access tokens, pinned certificates or your own CA.
- **Optional notifications** computed on the phone (WorkManager, about every 15 minutes, no push service, off by default) and a home-screen widget.
- **Demo mode** with built-in sample data, so you can look around before connecting anything.
- English and Italian UI, three visual styles plus light/dark following the phone, Android 12 or newer.

## Privacy and security
- No developer-operated server: the app only contacts the servers you configure. The one exception is cover art, which is loaded directly from TMDB/TheTVDB.
- API keys and passwords are stored with the Android Keystore (AES-GCM), with an optional biometric/PIN lock.
- Encrypted backup/export (PBKDF2 + AES-256-GCM); Android system backup is disabled.
- Screens are protected from screenshots (`FLAG_SECURE`) in release builds.
- HTTPS by default. Plain HTTP is allowed only if you explicitly enable it for a service, and only towards local addresses.
- Certificate options per service: system CAs, a pinned server certificate (SHA-256, trust on first use), or your own CA.
- See the [privacy policy](docs/PRIVACY.en.md) and the [Play data safety notes](docs/PLAY-DATASAFETY.md).

## Build from source
You need JDK 17, Gradle 8.10.2 and the Android SDK 36.

```
gradle :app:assembleDebug :app:testDebugUnitTest
```

The unit tests (JVM only, no emulator) cover the network clients with a mock web server, TLS pinning, the encrypted vault and the demo data. `python3 tools/check-i18n.py` checks that the Italian and English strings stay in sync.

Release signing reads the key from environment variables and never from the repository: see [docs/RELEASE.md](docs/RELEASE.md).

## Documentation
- [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md): how the app is built, security model, tests, build, how to add a service (also in Italian: [docs/ARCHITETTURA.md](docs/ARCHITETTURA.md)).
- [docs/PRIVACY.en.md](docs/PRIVACY.en.md) / [docs/PRIVACY.md](docs/PRIVACY.md): privacy policy (English / Italian).
- [docs/RELEASE.md](docs/RELEASE.md): signing and release.

## AI disclosure
Much of the code was written with AI assistance (Claude Code) under the maintainer's direction. The project has 98 unit tests, was checked with independent AI-assisted security reviews and a secret scanner (gitleaks), and the source is fully public so you can check it yourself.

## Contributing
Bug reports and ideas are welcome as GitHub issues. Please do not include API keys, passwords or private addresses in issues.

## License
GPL-3.0, see [LICENSE](LICENSE). Third-party libraries are listed in [NOTICE](NOTICE).
