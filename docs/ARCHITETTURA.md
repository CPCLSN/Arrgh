# ARRGH: architettura e guida per chi sviluppa

Documento tecnico dell'app (aggiornato alla 0.38.2, 2026-12-29). English version: [ARCHITECTURE.md](ARCHITECTURE.md).

## 1. Cos'è
App Android (Kotlin, Jetpack Compose, Material 3) che fa da pannello di controllo per i servizi che l'utente già ha a casa: Sonarr, Radarr, Prowlarr, Seerr, Tautulli e i client di download Transmission, qBittorrent, Deluge, SABnzbd, NZBGet. Nome pubblico **ARRGH** ("ARRGH Remains Gloriously Homemade"), sviluppatore **The Pirate Studio**, contatto support@arrgh.app, sito arrgh.app, licenza **GPL-3.0**, app a pagamento una tantum su Google Play.

Principi non negoziabili:
- **Solo sul dispositivo**: nessun server dello sviluppatore, nessun account, nessuna telemetria, nessuna pubblicità, nessun SDK di terze parti con rete. L'app parla solo con gli indirizzi che l'utente configura (più le locandine da TMDB/TVDB, scaricate direttamente).
- **Segreti sempre cifrati** (Android Keystore + AES-GCM), backup di sistema disattivato, schermate protette (`FLAG_SECURE`).
- **HTTPS**; HTTP in chiaro solo con consenso esplicito per servizio e solo verso la rete locale.
- L'app dichiara solo `INTERNET` e `POST_NOTIFICATIONS` (chiesto solo se si accendono le notifiche); le librerie ne aggiungono altri tecnici (biometria, stato rete, avvio, servizi in primo piano). Niente posizione, fotocamera, file.

## 2. Dati tecnici
| | |
|---|---|
| Namespace | `dev.arrgh.app` (pacchetto Kotlin) |
| applicationId | `app.arrgh.android` (**non cambiarlo mai più**: è quello pubblicato) |
| minSdk / target / compile | 31 / 36 / 36 |
| Toolchain | JDK 17, Gradle 8.10.2, Compose BOM 2025.05.01, Kotlin con plugin Compose |
| Dipendenze | OkHttp 4.12, Coil 2.7 (immagini), WorkManager 2.10, androidx.biometric, zxing-core (solo per *disegnare* il QR del backup) |
| Release | minificata (R8) e con risorse ridotte; firma da variabili d'ambiente (`ARRGH_KEYSTORE`, `ARRGH_KS_PASS`) |

## 3. Struttura del codice (`app/src/main/kotlin/dev/arrgh/app/`)
```
MainActivity.kt        Activity unica (singleTop); gestisce intent magnet:, .torrent e arrgh://import
I18n.kt                ArrghApplication + tr(@StringRes, args) + appLocale()
data/
  Profile.kt           ServiceType, Profile (un servizio configurato), CfToken, Vault (profili + token)
  SecureStore.kt       cifratura del Vault con il Keystore, blocco biometrico/PIN
  Backup.kt            backup cifrato (PBKDF2 600k + AES-256-GCM), formato "ARRGH1."
net/
  Http.kt              unico punto che costruisce il client OkHttp di un servizio; describeError()
  Tls.kt, LocalNet.kt  modalità certificato (sistema / fissato / CA personale); riconoscimento rete locale
  LanRoute.kt, Wol.kt  indirizzo di casa con ripiego; Wake-on-LAN
  ArrClient.kt         base Sonarr/Radarr (API v3): get/send, coda, release, salute
  RadarrClient.kt, SonarrClient.kt, TautulliClient.kt, TransmissionClient.kt
  DownloadClients.kt   qBittorrent, SABnzbd, NZBGet, Deluge + DlItem/DlState comuni
  Extras.kt            ProwlarrClient e SeerrClient
  CoverMatch.kt        abbina un nome di torrent a una locandina interrogando Radarr/Sonarr
  Services.kt          Services.test(profilo): "Prova connessione"
  Demo.kt              modalità demo (vedi §10)
notify/Notify.kt       notifiche locali (WorkManager) + NotifyVault
widget/                widget Home a istantanea (ArrghWidget, WidgetSnapshot)
ui/                    schermate Compose (vedi §6); components/ = mattoni riusabili; theme/ = colori, forme, tipografia
```

## 4. Servizi e client
`ServiceType` elenca i tipi; ogni tipo ha un client in `net/`. `Profile.apiKey` dice se il campo "secret" è una API key (Sonarr, Radarr, Tautulli, SABnzbd, Prowlarr, Seerr) oppure una password (con `user` per Transmission, qBittorrent, NZBGet). La chiave API va in header (`X-Api-Key`), mai nell'URL; unica eccezione SABnzbd, che la vuole nel corpo della richiesta POST.

| Tipo | Client | API | Note |
|---|---|---|---|
| Sonarr / Radarr | `SonarrClient` / `RadarrClient` su `ArrClient` | v3 | Le copertine passano da `/api/v3/mediacover/<id>/poster.jpg` (il vecchio `/MediaCover/` risponde 302 al login) |
| Prowlarr | `ProwlarrClient` | v1 | Ricerca sugli indexer e invio al client di download configurato in Prowlarr |
| Seerr | `SeerrClient` | v1 | Richieste (approva/rifiuta), discover, ricerca, scheda titolo in italiano |
| Tautulli | `TautulliClient` | `?cmd=` | Accetta `X-Api-Key`; sessioni, cronologia, utenti, statistiche, librerie |
| Transmission | `TransmissionClient` | RPC | Handshake con `X-Transmission-Session-Id` |
| qBittorrent, Deluge, SABnzbd, NZBGet | `DownloadClients.kt` | varie | Tutti producono `DlItem` con `DlState` comune |

`Hub` (ui/Hub.kt) è lo stato condiviso: **un solo giro di richieste ogni 5 secondi** per tutti i client di download, più un controllo di raggiungibilità per gli altri servizi ogni minuto. Alimenta il Timone (pillola in alto), l'elenco Attività e la Plancia.

## 5. Sicurezza e rete
- **Vault** (`Profile.kt` → JSON `{"v":2,"profiles":[...],"tokens":[...]}`), cifrato in `SecureStore` con una chiave del Keystore non esportabile.
  - Blocco attivo (predefinito): chiave legata allo sblocco biometrico/PIN, usabile per 120 s (`AUTH_WINDOW_S`); l'app si riblocca dopo 30 s in background (`RELOCK_MS`). Lettura/scrittura fuori finestra lanciano `UserNotAuthenticatedException` e la UI chiede lo sblocco.
  - Blocco spento (scelta dell'utente): chiave senza sblocco.
  - I vault vecchi devono restare leggibili: ogni cambio di schema ha un test di compatibilità (`CoreTest`).
- **`Http.client(profilo)`** è l'unico modo di avere un client OkHttp:
  - primo intercettore: modalità demo (§10); poi scelta indirizzo di casa/principale (`LanRoute`) e decorazione con header del servizio e token Cloudflare Access;
  - `followRedirects(false)`: un redirect al login non va mai seguito;
  - timeout 8 s di connessione, 20 s di lettura (la ricerca interattiva delle release usa un client con timeout più lungo);
  - HTTP in chiaro permesso solo se `allowHttp` del servizio **e** `LocalNet.isLocalHost(host)` (RFC1918, loopback, link-local, ULA, CGNAT/Tailscale; risolve anche i nomi). Il manifest ammette il cleartext a livello di sistema, **il limite sta nel codice**.
  - `describeError()` traduce le eccezioni di rete in frasi chiare (indirizzo sconosciuto, connessione rifiutata, timeout, TLS, risposta non JSON = pagina HTML di un proxy).
- **Certificati** per servizio (`Tls.kt`): *Sistema* (CA del telefono), *Fissa* (SHA-256 del certificato foglia, TOFU; solo il primo certificato della catena puo' corrispondere all'impronta; nome host non verificato), *CA personale* (PEM importato come unica radice; adatto a CA interne che rinnovano il certificato).
- **Header personalizzati** e **Cloudflare Access** (service token condivisi fra servizi, `CfToken`, `cfTokenId` ha precedenza sugli header omonimi).
- **Backup** (`Backup.kt`): password → PBKDF2-HMAC-SHA256 600.000 iterazioni → AES-256-GCM, intestazione autenticata (AAD). Formato testo `ARRGH1.` + base64url. Condivisibile come file, link `arrgh://import#…` o QR (disegnato con zxing, nessuna fotocamera nell'app). I servizi demo non entrano mai nel backup.
- **Cosa resta su disco in chiaro** (e perché): preferenze di interfaccia (`ui`: ordinamenti, filtri, cartelle preferite, abbinamenti copertine) e l'istantanea del widget (`widget_snapshot`: solo i numeri scelti, mai credenziali). Con le notifiche accese esiste una **seconda copia degli accessi** (`notify_vault`) cifrata con una chiave del Keystore *non* legata allo sblocco, perché il lavoro in background non può chiedere la biometria; si cancella quando si spengono le notifiche.
- **Intent in ingresso**: `magnet:` e `.torrent` non aggiungono mai nulla da soli (dialogo di conferma dopo lo sblocco; solo verso i client di download). `arrgh://import` apre solo la richiesta della password.

## 6. Interfaccia
Compose puro, una sola Activity. Navigazione in `ui/ArrghApp.kt`:
- Barra in basso, 4 schede: **Plancia** (0), **Download** (1), **Libreria** (2: Radarr/Sonarr, sottoschede), **Esplora** (3: *Scopri* con Seerr/Tautulli, *Release* con Prowlarr, *Richieste* con Seerr).
- Fuori barra: **Impostazioni** (4) e **Plex/Tautulli** (5, dalla Plancia o dal registro di bordo).
- In alto il **Timone** (banda in tempo reale, tocco = limiti di velocità, hamburger = **registro di bordo**, cioè il drawer con i servizi per gruppo e il loro stato).
- Dalla schermata principale serve un **secondo Indietro entro 2 s** per uscire (toast); gli altri `BackHandler` hanno la precedenza.
- Finestre di dettaglio a tutto schermo = `FullScreenDialog` (flag `LAYOUT_IN_SCREEN|NO_LIMITS` + padding `safeDrawing`): bug di inset e scroll sono stati risolti solo provando su **emulatore**, non con Robolectric.

Tema (`ui/theme/`): tre stili (**Notte** predefinito con tinta per servizio, **Bandiera nera** nero e oro `#FFC93C`, **Colori dallo sfondo** Material You), chiaro/scuro di sistema, font di sistema. Spaziature solo da `Space`, raggi da `AppShapes`/`Radii`. I colori di stato sono sempre accompagnati da testo/pallino (mai solo colore).

Icona: due `activity-alias` (`.IconDefault` con teschio, attivo; `.IconPlain` senza teschio, disattivato). `ui/AppIcon.kt` abilita il nuovo e poi disabilita il vecchio con `PackageManager.setComponentEnabledSetting(DONT_KILL_APP)`; su Android 16 il cambio chiude comunque l'app (lo dice la nota in Impostazioni).

## 7. Notifiche locali (`notify/Notify.kt`)
Nessun server push. `WorkManager` esegue un lavoro periodico (~15 min, minimo di Android, raggruppato dal sistema) che interroga i servizi dell'utente e confronta con lo stato salvato (`notify_state`). Tre tipi (`NotifyKind`): download completati, nuovi arrivi, richieste da approvare. **Spente per impostazione predefinita**; il primo giro dopo l'accensione è la linea di base e non notifica. Servizi demo esclusi.

## 8. Widget (`widget/`)
A tessere, ridimensionabile. Non ha credenziali e non apre la rete: mostra un'istantanea di testo che l'app scrive mentre è sbloccata (`WidgetSnapshot`), con le sole voci scelte in Impostazioni → Widget. Se il blocco è attivo e l'app non viene aperta, il widget resta fermo all'ultimo aggiornamento (con l'ora). Servizi demo esclusi.

## 9. Traduzioni (italiano + inglese)
- Lingua predefinita del codice = **italiano** (`res/values/strings.xml`), inglese in `res/values-en/strings.xml`. Selezione per app tramite `locales_config`.
- Fuori dalla composizione si usa `tr(R.string.x, args)` (usa il contesto dell'applicazione); dentro, `stringResource`. Date e numeri con `appLocale()`.
- Convenzione dei nomi: `s_*` (frasi estratte), `t_*_<hash>` (estratte automaticamente), `n_*`, `z_*`, `d_*` (demo/feedback), `x_*` (stati ed etichette), `g_*` (guida al primo avvio), `i_*` (icona). Per le nuove chiavi va bene qualunque nome chiaro.
- **Ogni testo nuovo va in entrambi i file.** Verifica: `python3 tools/check-i18n.py` (chiavi e segnaposto `%1$s`/`%2$d` uguali; `app_name` solo in IT è voluto).
- Nei test unitari `TestI18n.install()` fornisce le stringhe senza contesto Android.
- Non lasciare mai letterali italiani nel codice: con l'interfaccia in inglese compaiono in italiano. Confronti tra stringhe tradotte (es. nomi di schede) sono un bug in attesa: confrontare con la stessa `tr()`.

## 10. Modalità demo (`net/Demo.kt`)
Pensata per chi vuole provare l'app senza server. **Impostazioni → "Prova con dati di esempio"** (visibile solo a vault vuoto) aggiunge sei servizi `Demo · …` (Transmission, Radarr, Sonarr, Seerr, Tautulli, Prowlarr).
- Il primo intercettore di `Http.client` riconosce l'host `demo.arrgh.invalid` e risponde con JSON incorporato: **nessuna rete**. Prefissi di percorso: `/t/` Transmission, `/r/` Radarr, `/s/` Sonarr, `/se/` Seerr, `/ta/` Tautulli, `/p/` Prowlarr. Le scritture (metodo ≠ GET) rispondono `{}` e non cambiano nulla; percorso sconosciuto = 404.
- Dati inventati (titoli di fantasia, Linux ISO per i download), senza locandine (niente rete). I dati sono costruiti in modo da dare numeri coerenti tra Plancia, Download e Libreria.
- `Demo.withoutDemo(vault)` è applicato a notifiche, widget e backup: la demo non finisce mai lì. Si rimuove con "Rimuovi i servizi di esempio".
- Per aggiungere un endpoint al demo: estendere il ramo giusto di `Demo.kt` **e** il test in `DemoTest`.

## 11. Test
`gradle :app:testDebugUnitTest` (98 test, JVM pura con `org.json` di test, MockWebServer e okhttp-tls; niente emulatore):
- `CoreTest`: protocolli dei client contro MockWebServer (Transmission, Sonarr, Radarr, Tautulli, release/grab, magnet), vault e formato vecchio, token Cloudflare, TLS (certificato fissato/CA). `PolishTest`: messaggi d'errore, redirect al login, stato dei servizi e nuovi tentativi, titoli, orari, copertine. `DemoTest`: i client veri contro la demo, scritture ignorate, demo fuori dal backup. Le altre parti (qBittorrent, backup, notifiche…) hanno test sparsi nei file elencati dal report di Gradle.
- `DelugeLiveTest` gira solo con `-Pdeluge.url=… -Pdeluge.hash=…` contro un Deluge vero.
- **Anteprime di design** (`-Ppreviews`, Robolectric con grafica nativa): scrivono PNG in `design-previews/` (ignorata da git). Includono `StoreShotsTest` e `StoreIconTest`, che generano le immagini dello store. Non vedono bug di finestra/inset: per quelli serve l'emulatore.
- Le regole di sviluppo: nessun test di scrittura contro servizi veri (solo MockWebServer e GET reali); mostrare sempre gli errori 400 dei servizi (`Http.arrErrors`).

## 12. Build e release
```
# JAVA_HOME (JDK 17), ANDROID_HOME (SDK 36) e Gradle 8.10.2 nel PATH
gradle --no-daemon -q :app:assembleDebug :app:testDebugUnitTest
```
Release firmata: `ARRGH_KEYSTORE=<file.jks> ARRGH_KS_PASS=<password> gradle :app:bundleRelease :app:assembleRelease` (senza le due variabili la release resta non firmata). Il file `.jks` non sta nel repository. Si alza `versionCode` (intero crescente, mai riusato) e `versionName` in `app/build.gradle.kts` a ogni caricamento su Play. Impronta SHA-256 del certificato di caricamento: `F0:7B:CA:7B:55:06:56:3D:76:02:7B:2B:7C:DE:C6:23:99:39:54:46:59:2B:BC:C0:B5:FF:83:5B:28:E8:2D:E1` (con Play App Signing è solo la chiave di *caricamento*, ripristinabile dalla Play Console).

## 13. Come aggiungere un nuovo tipo di servizio (lista di controllo)
1. `data/Profile.kt`: nuovo valore in `ServiceType` (`key`, etichetta), decidere `apiKey`/`usesUser`/`isDownloadClient`.
2. `net/`: client nuovo (usa `Http.client(profilo)`; chiave API in header; errori con `ApiException` e messaggi tradotti), più `Services.test()` con una `status()`.
3. Se è un client di download: produrre `DlItem` e collegarlo a `Hub`/Attività.
4. UI: voce nel registro di bordo (`GROUPS` in `Drawer.kt`), schermata, icona in `serviceIcon()` (`SettingsScreen.kt`), tinta in `ServiceTint` (`theme/Color.kt`), porta predefinita in `defaultPort()` (`SettingsScreen.kt`, suggerimento nel form servizio).
5. Demo: dati in `Demo.kt` + test in `DemoTest`; aggiornare l'elenco della nota `d_demo_nota`.
6. Stringhe IT+EN, `check-i18n.py`.
7. Test con MockWebServer (forma delle risposte verificata con GET reali).
8. **Documenti pubblici**: informativa privacy (`docs/PRIVACY*.md`, `site/privacy/`), note Data safety (`docs/PLAY-DATASAFETY.md`), elenco dei marchi "non affiliato" nella scheda dello store, descrizione dello store. Se il servizio passa da un server di terzi (es. un account cloud), la frase "parla solo con i server che configuri tu" non è più vera e va riscritta ovunque.

## 14. Limiti noti
- Le locandine arrivano da TMDB/TVDB direttamente (l'IP del telefono è visibile a quei servizi: dichiarato nell'informativa).
- Il widget non si aggiorna con l'app bloccata e chiusa (scelta di sicurezza).
- La finestra di sblocco di 120 s: un salvataggio dopo la scadenza chiede di nuovo lo sblocco.
- Se l'indirizzo di casa di un servizio e' in HTTP (consentito esplicitamente dall'utente), su una Wi-Fi altrui un host diverso con lo stesso IP privato potrebbe ricevere le credenziali; con HTTPS e controllo del certificato il problema non c'e'.
- Bug di layout con font al 150%+ e schermi grandi/orizzontale non sono stati verificati sistematicamente (in programma).
