package com.rohan.calmports.ports

/** An app that can be opened calmly. */
data class PortedApp(val id: String, val label: String, val packageName: String)

object PortedApps {
    val all: List<PortedApp> = listOf(
        PortedApp("whatsapp", "WhatsApp", "com.whatsapp"),
        PortedApp("whatsapp-business", "WhatsApp Business", "com.whatsapp.w4b"),
    )
}
