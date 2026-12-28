# Sezione "Sicurezza dei dati" di Google Play (note per lo sviluppatore)
- Dati raccolti: **nessuno** (i dati restano sul dispositivo o vanno a server scelti dall'utente; Google considera "raccolta" solo l'invio fuori dal dispositivo verso lo sviluppatore o terze parti per conto dello sviluppatore).
- Dati condivisi: **nessuno**.
- Dati cifrati in transito: **non dichiarabile in modo assoluto** — dipende dall'indirizzo che l'utente configura (HTTPS consigliato; HTTP solo con consenso esplicito). Rispondere in modo coerente con questa nota.
- Possibilità di richiedere la cancellazione: non applicabile (nessun dato presso lo sviluppatore).
- Da rivedere se si aggiunge Google Play Billing o qualsiasi SDK di terze parti.
