package com.hasanege.materialtv.cast

/** Dispositivo MediaRenderer DLNA/UPnP descoberto na rede Wi-Fi local (Samsung, LG, Sony, Philips, etc.). */
data class DlnaDevice(
    val id: String,
    val friendlyName: String,
    val descriptionUrl: String,
    val avTransportControlUrl: String,
    val avTransportServiceType: String
)
