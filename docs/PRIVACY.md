# Informativa sulla privacy di ARRGH

Ultimo aggiornamento: 12 dicembre 2026

ARRGH è un'app Android che funziona come pannello di controllo per servizi che **tu** installi e gestisci sui **tuoi** server (per esempio Sonarr, Radarr, Prowlarr, Seerr, Tautulli e client di download come Transmission, qBittorrent, Deluge, SABnzbd, NZBGet). Questa informativa spiega quali dati tratta l'app, dove vanno e dove restano.

**In breve: lo sviluppatore non riceve nessun dato.** ARRGH non ha account, non ha server dello sviluppatore, non contiene pubblicità, strumenti di analisi o di segnalazione degli arresti anomali (crash).

## 1. Titolare e contatti

Sviluppatore: The Pirate Studio
Contatto per la privacy: support@arrgh.app

Poiché l'app non trasmette dati allo sviluppatore, lo sviluppatore non conserva dati personali degli utenti dell'app. I dati restano sul tuo telefono e sui server che configuri tu, dei quali sei tu il titolare.

## 2. Dati salvati sul telefono

Tutto resta nella memoria privata dell'app, non accessibile alle altre app:

- **Accessi ai servizi**: indirizzi, chiavi API, nomi utente e password dei servizi che aggiungi, ed eventuali token di Cloudflare Access e certificati. Sono cifrati con AES-256-GCM e la chiave sta nell'Android Keystore (non esportabile). Con il blocco attivo (predefinito) la chiave si usa solo dopo lo sblocco con biometria o PIN.
- **Preferenze**: tema, filtri, librerie nascoste, indexer esclusi, ultime ricerche su Prowlarr, cartelle preferite, abbinamenti tra download e copertine.
- **Immagini in cache**: locandine e sfondi già scaricati, per non riscaricarli.
- **Widget**: se lo attivi, i numeri scelti da te (per esempio velocità e download attivi) vengono salvati in chiaro per poterli mostrare sulla schermata Home anche con l'app bloccata. Nessuna chiave o password.
- **Notifiche** (facoltative, spente per impostazione predefinita): se le accendi, l'app conserva una seconda copia degli accessi ai servizi, cifrata nell'Android Keystore ma utilizzabile senza sblocco, per poter controllare i servizi ad app chiusa; conserva inoltre lo stato dell'ultimo controllo (identificativi dei download in corso, data dell'ultimo arrivo, identificativi delle richieste). Quando spegni le notifiche la copia e lo stato vengono cancellati.

Il backup automatico di Android è disattivato: questi dati non finiscono nel backup cloud del telefono. Disinstallando l'app vengono cancellati.

## 3. Con chi si collega l'app

- **I tuoi server**: l'app si collega solo agli indirizzi che inserisci tu, per leggere e comandare i servizi (elenco dei download, libreria, richieste, statistiche di Plex tramite Tautulli). I dati che vedi nell'app (titoli, cronologia di visione, nomi degli utenti del tuo Plex) arrivano dai tuoi server e non vengono inviati altrove.
- **Locandine da TMDB e TheTVDB**: le immagini dei titoli che non stanno sui tuoi server (copertine dei download, titoli di Esplora) vengono scaricate direttamente da `image.tmdb.org` o dai server di immagini indicati da Sonarr, Radarr e Seerr (per esempio TheTVDB). Come per ogni immagine sul web, quei servizi vedono l'indirizzo IP del telefono e quale immagine viene chiesta. L'app non invia loro altro. Si applicano le informative di [TMDB](https://www.themoviedb.org/privacy-policy) e di [TheTVDB](https://thetvdb.com).
- **Wake-on-LAN** (se lo usi): l'app invia un pacchetto di risveglio nella tua rete locale.
- **Google Play**: l'installazione, gli aggiornamenti e l'eventuale pagamento passano da Google Play secondo le condizioni di Google. Lo sviluppatore non riceve i tuoi dati di pagamento.

L'app non usa servizi di notifica push: le notifiche sono calcolate sul telefono.

## 4. Permessi Android

- **Internet**: per collegarsi ai tuoi server e scaricare le locandine.
- **Notifiche**: chiesto solo quando accendi le notifiche.
- **Biometria/PIN**: lo sblocco è gestito da Android; l'app non riceve né conserva dati biometrici.

L'app non chiede posizione, fotocamera, microfono, contatti né accesso ai file. I file `.torrent` e i link magnet arrivano solo quando li condividi tu con l'app, e vengono aggiunti solo dopo una tua conferma.

## 5. Condivisione, vendita, finalità

Nessun dato viene venduto, ceduto o usato per pubblicità o profilazione. I dati sono trattati solo per far funzionare le funzioni che usi.

## 6. Sicurezza

Le schermate dell'app sono protette dalla cattura (screenshot e anteprime delle app recenti). Il collegamento HTTP non cifrato a un servizio è permesso solo se lo autorizzi esplicitamente per quel servizio. Il backup delle impostazioni che puoi esportare è cifrato con una password scelta da te: custodiscila, senza di essa il backup non si può aprire.

## 7. Minori

L'app non è destinata ai minori di 14 anni e non raccoglie consapevolmente dati di minori.

## 8. I tuoi diritti

Poiché lo sviluppatore non detiene tuoi dati, le richieste di accesso, rettifica o cancellazione si esercitano direttamente sull'app: puoi modificare o eliminare servizi e preferenze dalle Impostazioni, spegnere le notifiche (che cancella la copia degli accessi) o disinstallare l'app. Per domande scrivi al contatto indicato sopra. Hai diritto di proporre reclamo al Garante per la protezione dei dati personali.

## 9. Modifiche

Eventuali modifiche a questa informativa saranno pubblicate su questa pagina con la nuova data di aggiornamento.
