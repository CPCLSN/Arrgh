# ARRGH Privacy Policy

Last updated: December 12, 2026

ARRGH is an Android app that works as a control panel for services that **you** install and manage on **your** servers (for example Sonarr, Radarr, Prowlarr, Seerr, Tautulli and download clients like Transmission, qBittorrent, Deluge, SABnzbd, NZBGet). This policy explains what data the app processes, where it goes and where it stays.

**In short: the developer receives no data.** ARRGH has no accounts, no developer servers, no ads, no analytics or crash reporting tools.

## 1. Data controller and contacts

Developer: The Pirate Studio
Privacy contact: support@arrgh.app

Since the app does not transmit data to the developer, the developer does not retain any personal data of app users. Data stays on your phone and on the servers you configure, of which you are the controller.

## 2. Data stored on the phone

Everything stays in the app's private storage, not accessible to other apps:

- **Service credentials**: addresses, API keys, usernames and passwords of the services you add, plus any Cloudflare Access tokens and certificates. They are encrypted with AES-256-GCM and the key is stored in the Android Keystore (non-exportable). With the lock enabled (default), the key is only used after unlocking with biometrics or PIN.
- **Preferences**: theme, filters, hidden libraries, excluded indexers, recent Prowlarr searches, favorite folders, matches between downloads and artwork.
- **Cached images**: posters and backgrounds already downloaded, to avoid downloading them again.
- **Widgets**: if you enable them, the numbers you choose (for example speed and active downloads) are stored in plain text so they can be shown on the Home screen even with the app locked. No keys or passwords.
- **Notifications** (optional, off by default): if you turn them on, the app keeps a second copy of the service credentials, encrypted in the Android Keystore but usable without unlocking, so it can check the services while the app is closed; it also keeps the state of the last check (IDs of in-progress downloads, date of the last arrival, request IDs). When you turn off notifications, the copy and the state are deleted.

Android's automatic backup is disabled: this data does not end up in the phone's cloud backup. Uninstalling the app deletes it.

## 3. What the app connects to

- **Your servers**: the app only connects to the addresses you enter, to read and control the services (download list, library, requests, Plex stats via Tautulli). The data you see in the app (titles, watch history, names of your Plex users) comes from your servers and is not sent anywhere else.
- **Artwork from TMDB and TheTVDB**: images for titles that are not on your servers (download covers, Discover titles) are downloaded directly from `image.tmdb.org` or from the image servers indicated by Sonarr, Radarr and Seerr (for example TheTVDB). As with any image on the web, those services see the phone's IP address and which image is requested. The app sends them nothing else. The policies of [TMDB](https://www.themoviedb.org/privacy-policy) and [TheTVDB](https://thetvdb.com) apply.
- **Wake-on-LAN** (if you use it): the app sends a wake-up packet on your local network.
- **Google Play**: installation, updates and any payment go through Google Play under Google's terms. The developer does not receive your payment data.

The app does not use push notification services: notifications are computed on the phone.

## 4. Android permissions

- **Internet**: to connect to your servers and download artwork.
- **Notifications**: requested only when you turn on notifications.
- **Biometrics/PIN**: unlocking is handled by Android; the app does not receive or store biometric data.

The app does not request location, camera, microphone, contacts or file access. `.torrent` files and magnet links only arrive when you share them with the app, and are only added after your confirmation.

## 5. Sharing, selling, purposes

No data is sold, transferred or used for advertising or profiling. Data is processed only to make the features you use work.

## 6. Security

The app's screens are protected against capture (screenshots and recent apps previews). Unencrypted HTTP connections to a service are only allowed if you explicitly authorize them for that service. The settings backup you can export is encrypted with a password of your choice: keep it safe, without it the backup cannot be opened.

## 7. Minors

The app is not intended for children under 14 and does not knowingly collect data from minors.

## 8. Your rights

Since the developer holds no data about you, requests for access, rectification or erasure are exercised directly in the app: you can modify or delete services and preferences from Settings, turn off notifications (which deletes the credentials copy) or uninstall the app. For questions, write to the contact above. You have the right to lodge a complaint with the Italian Data Protection Authority (Garante per la protezione dei dati personali).

## 9. Changes

Any changes to this policy will be published on this page with the new update date.
