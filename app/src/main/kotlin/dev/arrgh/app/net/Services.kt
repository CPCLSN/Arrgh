package dev.arrgh.app.net

import dev.arrgh.app.data.Profile
import dev.arrgh.app.data.ServiceType

object Services {
    /** Prova la connessione e restituisce nome e versione del servizio (lancia in caso di errore). */
    fun test(p: Profile): String = when (p.type) {
        ServiceType.TRANSMISSION -> TransmissionClient(p).status()
        ServiceType.SONARR, ServiceType.RADARR -> ArrClient(p).status()
        ServiceType.TAUTULLI -> TautulliClient(p).status()
        ServiceType.QBITTORRENT -> QbitClient(p).status()
        ServiceType.DELUGE -> DelugeClient(p).status()
        ServiceType.SABNZBD -> SabClient(p).status()
        ServiceType.NZBGET -> NzbGetClient(p).status()
        ServiceType.PROWLARR -> ProwlarrClient(p).status()
        ServiceType.SEERR -> SeerrClient(p).status()
    }
}
