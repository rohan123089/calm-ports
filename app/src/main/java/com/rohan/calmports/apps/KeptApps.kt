package com.rohan.calmports.apps

import com.rohan.calmports.ports.PortedApp

/**
 * An app you removed but want back quickly. [gone] turns true once the phone no longer has it, so one you were
 * only asked about (and kept) is not mistaken for one that came back.
 */
data class KeptApp(val packageName: String, val label: String, val gone: Boolean = false)

/** Which removed apps the drawer still shows. Nothing here touches the phone. */
object KeptApps {
    data class Result(val kept: List<KeptApp>, val shelf: List<PortedApp>)

    fun keep(current: List<KeptApp>, app: PortedApp): List<KeptApp> =
        current.filter { it.packageName != app.packageName } + KeptApp(app.packageName, app.label)

    fun forget(current: List<KeptApp>, packageName: String): List<KeptApp> = current.filter { it.packageName != packageName }

    /** [archived] is what Android itself says is archived, wherever it was archived from. */
    fun reconcile(current: List<KeptApp>, installed: Set<String>, archived: List<PortedApp>): Result {
        val kept = current.mapNotNull { k ->
            when {
                k.packageName !in installed -> k.copy(gone = true)
                k.gone -> null
                else -> k
            }
        }
        val fromAndroid = archived.filter { it.packageName !in installed }
        val known = fromAndroid.mapTo(HashSet()) { it.packageName }
        val remembered = kept.filter { it.gone && it.packageName !in known }.map { PortedApp(it.packageName, it.label, it.packageName) }
        return Result(kept, (fromAndroid + remembered).distinctBy { it.packageName }.sortedBy { it.label.lowercase() })
    }

    fun serialize(kept: List<KeptApp>): String =
        kept.joinToString("\n") { "${it.packageName}\t${if (it.gone) 1 else 0}\t${it.label.replace(Regex("[\\t\\r\\n]+"), " ").trim()}" }

    fun deserialize(raw: String?): List<KeptApp> = raw.orEmpty().lines().mapNotNull { line ->
        val parts = line.split('\t', limit = 3)
        if (parts.size < 3 || parts[0].isBlank()) null else KeptApp(parts[0], parts[2].ifBlank { parts[0] }, parts[1] == "1")
    }.distinctBy { it.packageName }
}
