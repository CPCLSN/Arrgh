# Compilare e firmare una release

La chiave di caricamento NON sta nel repository. La firma di rilascio legge due variabili d'ambiente (alias della chiave: `arrgh-upload`):

    ARRGH_KEYSTORE=/percorso/della/chiave.jks ARRGH_KS_PASS=<password> gradle :app:bundleRelease

L'AAB firmato sta in `app/build/outputs/bundle/release/app-release.aab` (da caricare su Play Console con Play App Signing). Senza le due variabili la release resta non firmata.

Impronta SHA-256 del certificato di caricamento: F0:7B:CA:7B:55:06:56:3D:76:02:7B:2B:7C:DE:C6:23:99:39:54:46:59:2B:BC:C0:B5:FF:83:5B:28:E8:2D:E1

applicationId: `app.arrgh.android` (dominio arrgh.app). Non cambiarlo dopo la prima pubblicazione.
Informativa privacy pubblica: `site/privacy` (arrgh.app/privacy). Contatto: support@arrgh.app.
