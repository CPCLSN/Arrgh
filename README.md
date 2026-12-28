# ARRGH

Telecomando Android per i servizi del tuo media server di casa: Sonarr, Radarr, Prowlarr, Seerr, Tautulli e i client di download (Transmission, qBittorrent, Deluge, SABnzbd, NZBGet). Funziona **solo sul dispositivo**: nessun server dello sviluppatore, nessun account, nessuna telemetria.

*ARRGH = ARRGH Remains Gloriously Homemade.* Sviluppatore: The Pirate Studio, <support@arrgh.app>, sito [arrgh.app](https://arrgh.app). Pacchetto Android `app.arrgh.android`, disponibile su [Google Play](https://play.google.com/store/apps/details?id=app.arrgh.android). Licenza **GPL-3.0** ([LICENSE](LICENSE), [NOTICE](NOTICE)).

## Documentazione
- [docs/ARCHITETTURA.md](docs/ARCHITETTURA.md): com'e' fatta l'app, sicurezza, test, build, come aggiungere un servizio.
- [docs/PRIVACY.md](docs/PRIVACY.md) / [PRIVACY.en.md](docs/PRIVACY.en.md): informativa sulla privacy; [docs/PLAY-DATASAFETY.md](docs/PLAY-DATASAFETY.md): note per Google Play.
- [docs/RELEASE.md](docs/RELEASE.md): firma e release.

## Compilare
Servono JDK 17, Gradle 8.10.2 e l'Android SDK 36.
```
gradle :app:assembleDebug :app:testDebugUnitTest
```
Principi di sicurezza: solo HTTPS (HTTP solo verso la rete locale e con consenso esplicito), segreti cifrati con l'Android Keystore, backup di sistema disattivato, nessuna telemetria.
