# ARRGH

### [▶ Scarica ARRGH da Google Play](https://play.google.com/store/apps/details?id=app.arrgh.android)

**Telecomando Android per i servizi del tuo media server di casa.** Parla **solo con i tuoi server**: nessun account, nessun cloud, nessun relay, nessuna analisi o telemetria.

*ARRGH = ARRGH Remains Gloriously Homemade.* · Sviluppatore: The Pirate Studio · <support@arrgh.app> · [arrgh.app](https://arrgh.app)
Pacchetto `app.arrgh.android` · [Google Play](https://play.google.com/store/apps/details?id=app.arrgh.android) (a pagamento, una tantum, senza pubblicità) · Licenza **GPL-3.0** ([LICENSE](LICENSE), [NOTICE](NOTICE))

[Read in English](README.md)

ARRGH e' un pannello di controllo per software che gia' usi. Non contiene server, indexer, downloader o contenuti e non e' affiliata ai progetti a cui si collega. Sonarr, Radarr, Prowlarr, Seerr, Tautulli, Plex, Transmission, qBittorrent, Deluge, SABnzbd e NZBGet sono marchi dei rispettivi titolari.

<p align="center">
  <img src="docs/img/dashboard.png" width="23%" alt="Dashboard">
  <img src="docs/img/downloads.png" width="23%" alt="Downloads">
  <img src="docs/img/library.png" width="23%" alt="Library">
  <img src="docs/img/explore.png" width="23%" alt="Explore">
</p>
<p align="center"><sub>Schermate dalla modalita' demo incorporata: titoli e dati sono inventati.</sub></p>

## Cosa fa
- **Plancia**: cosa e' arrivato, cosa si sta scaricando, spazio libero e stato di ogni servizio.
- **Download**: elenco in tempo reale da Transmission, qBittorrent, Deluge, SABnzbd o NZBGet, con locandine abbinate tramite Radarr/Sonarr, pausa/ripresa, limiti di velocita', aggiunta di magnet o `.torrent` dal menu Condividi.
- **Libreria**: Radarr e Sonarr con filtri, calendario e ricerca manuale delle release.
- **Esplora**: scoperta e richieste Seerr (approva o rifiuta), ricerca Prowlarr, statistiche Tautulli (Plex).
- **Piu' server insieme**, con indirizzo LAN e di riserva remoto, Wake-on-LAN, intestazioni HTTP personalizzate e token Cloudflare Access, certificati fissati o CA personale.
- **Notifiche facoltative** calcolate sul telefono (WorkManager, circa ogni 15 minuti, nessun servizio push, spente di default) e widget nella schermata Home.
- **Modalita' demo** con dati di esempio, per provare l'app senza collegare nulla.
- Interfaccia in italiano e inglese, tre stili grafici piu' tema chiaro o scuro come il telefono, Android 12 o successivo.

## Privacy e sicurezza
- Nessun server dello sviluppatore: l'app contatta solo i server che configuri. Unica eccezione: le locandine, caricate direttamente da TMDB/TheTVDB.
- Chiavi API e password con l'Android Keystore (AES-GCM), con blocco biometrico/PIN facoltativo.
- Backup/esportazione cifrati (PBKDF2 + AES-256-GCM); backup di sistema Android disattivato.
- Schermate protette dagli screenshot (`FLAG_SECURE`) nelle build di rilascio.
- HTTPS di default. HTTP in chiaro solo se lo abiliti per un servizio e solo verso indirizzi locali.
- Certificati per servizio: CA di sistema, certificato del server fissato (SHA-256, fiducia al primo uso) o CA personale.
- Vedi l'[informativa privacy](docs/PRIVACY.md) e le [note per Google Play](docs/PLAY-DATASAFETY.md).

## Compilare
Servono JDK 17, Gradle 8.10.2 e l'Android SDK 36.
```
gradle :app:assembleDebug :app:testDebugUnitTest
```
I test (solo JVM, senza emulatore) coprono i client di rete con un server finto, il pinning TLS, il vault cifrato e i dati demo. `python3 tools/check-i18n.py` controlla che le stringhe italiane e inglesi restino allineate. La firma di rilascio legge la chiave da variabili d'ambiente, mai dal repository: vedi [docs/RELEASE.md](docs/RELEASE.md).

## Documentazione
- [docs/ARCHITETTURA.md](docs/ARCHITETTURA.md): com'e' fatta l'app, sicurezza, test, build, come aggiungere un servizio (anche in inglese: [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md)).
- [docs/PRIVACY.md](docs/PRIVACY.md) / [docs/PRIVACY.en.md](docs/PRIVACY.en.md): informativa sulla privacy.
- [docs/RELEASE.md](docs/RELEASE.md): firma e release.

## Uso di AI
Gran parte del codice e' stata scritta con l'aiuto di un assistente AI (Claude Code), sotto la direzione del manutentore. Il progetto ha 98 test, e' stato controllato con revisioni di sicurezza indipendenti assistite da AI e con un analizzatore di segreti (gitleaks), e il sorgente e' pubblico: puoi verificarlo tu stesso.

## Contribuire
Segnalazioni e idee sono benvenute come issue su GitHub. Non inserire chiavi API, password o indirizzi privati nelle issue.

## Licenza
GPL-3.0, vedi [LICENSE](LICENSE). Librerie di terze parti in [NOTICE](NOTICE).
