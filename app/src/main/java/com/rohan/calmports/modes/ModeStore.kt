package com.rohan.calmports.modes

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Thin SharedPreferences persistence for modes, schedule, the mode picked by hand and open log. */
class ModeStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    init {
        if (prefs.getBoolean("sealed", false)) {
            prefs.edit()
                .remove("sealed")
                .remove("seal_month")
                .remove("seal_used")
                .remove("seal_until")
                .apply()
        }
    }

    fun modes(): List<Mode> {
        val raw = prefs.getString("modes", null) ?: return untouched()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { modeFrom(arr.getJSONObject(it)) }.take(Modes.MAX_MODES)
        } catch (_: Exception) {
            untouched()
        }
    }

    /** Modes nobody edited yet. A schedule or pick saved by an earlier version still means its Work, Personal and Wind-down. */
    private fun untouched(): List<Mode> =
        if (prefs.contains("schedule") || prefs.contains("override")) Modes.firstDefaults() else Modes.defaults()

    fun saveModes(modes: List<Mode>) {
        val arr = JSONArray()
        modes.take(Modes.MAX_MODES).forEach { arr.put(modeTo(it)) }
        prefs.edit().putString("modes", arr.toString()).apply()
    }

    fun schedule(): Schedule {
        val raw = prefs.getString("schedule", null) ?: return Schedule()
        return try {
            val arr = JSONArray(raw)
            Schedule((0 until arr.length()).map {
                val o = arr.getJSONObject(it)
                val days = o.optJSONArray("days")
                TimeWindow(
                    o.getInt("start"), o.getInt("end"), o.getInt("mode"),
                    if (days == null) Modes.EVERY_DAY else (0 until days.length()).map { i -> days.getInt(i) }.toSet(),
                )
            }.take(Schedule.MAX_WINDOWS))
        } catch (_: Exception) {
            Schedule()
        }
    }

    fun saveSchedule(s: Schedule) {
        if (!prefs.contains("modes")) saveModes(modes())
        val arr = JSONArray()
        s.windows.take(Schedule.MAX_WINDOWS).forEach {
            arr.put(JSONObject().put("start", it.startMinute).put("end", it.endMinute).put("mode", it.modeId).put("days", JSONArray(it.days.sorted())))
        }
        prefs.edit().putString("schedule", arr.toString()).apply()
    }

    /** The mode turned on by hand, or null to follow the schedule. One whose time is up is not returned. */
    fun pick(): Pick? {
        if (!prefs.contains("override")) return null
        val until = if (prefs.contains("override_until")) prefs.getLong("override_until", 0) else null
        return Pick(prefs.getInt("override", 0), until).takeIf { it.live(System.currentTimeMillis()) }
    }

    fun setPick(pick: Pick?) {
        // Written out first: which modes an untouched phone has depends on whether anything was saved before.
        if (!prefs.contains("modes")) saveModes(modes())
        val e = prefs.edit().remove("override").remove("override_until")
        if (pick != null) {
            e.putInt("override", pick.modeId)
            pick.untilMs?.let { e.putLong("override_until", it) }
        }
        e.apply()
    }

    fun openLog(): OpenLog = OpenLog.decode(prefs.getString("open_log", "") ?: "")

    fun saveOpenLog(log: OpenLog) {
        prefs.edit().putString("open_log", log.encode()).apply()
    }

    private fun modeTo(m: Mode) = JSONObject()
        .put("id", m.id)
        .put("name", m.name)
        .put("packages", JSONArray(m.packages.toList()))
        .put("cap", m.capMinutes)
        .put("gray", m.grayscale)
        .put("delayPackages", JSONArray(m.delayPackages.toList()))
        .put("delaySeconds", m.delaySeconds)
        .put("block", JSONArray(m.blockPackages.toList()))
        .put("hide", JSONArray(m.hidePackages.toList()))

    private fun modeFrom(o: JSONObject) = Mode(
        id = o.getInt("id"),
        name = o.getString("name"),
        packages = strings(o.optJSONArray("packages")),
        capMinutes = o.optInt("cap", 0),
        grayscale = o.optBoolean("gray", false),
        delayPackages = strings(o.optJSONArray("delayPackages")),
        delaySeconds = o.optInt("delaySeconds", 0),
        blockPackages = strings(o.optJSONArray("block")),
        hidePackages = strings(o.optJSONArray("hide")),
    )

    private fun strings(a: JSONArray?): Set<String> =
        if (a == null) emptySet() else (0 until a.length()).map { a.getString(it) }.toSet()

    private companion object {
        const val PREFS = "calm_modes"
    }
}
