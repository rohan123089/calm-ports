package com.rohan.calmports.modes

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Thin SharedPreferences persistence for modes, schedule, override, seal state and open log. */
class ModeStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun modes(): List<Mode> {
        val raw = prefs.getString("modes", null) ?: return Modes.defaults()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { modeFrom(arr.getJSONObject(it)) }.take(Modes.MAX_MODES)
        } catch (_: Exception) {
            Modes.defaults()
        }
    }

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
                TimeWindow(o.getInt("start"), o.getInt("end"), o.getInt("mode"))
            }.take(Schedule.MAX_WINDOWS))
        } catch (_: Exception) {
            Schedule()
        }
    }

    fun saveSchedule(s: Schedule) {
        val arr = JSONArray()
        s.windows.take(Schedule.MAX_WINDOWS).forEach {
            arr.put(JSONObject().put("start", it.startMinute).put("end", it.endMinute).put("mode", it.modeId))
        }
        prefs.edit().putString("schedule", arr.toString()).apply()
    }

    /** Manual override mode id, or null for "follow the schedule". */
    fun override(): Int? = if (prefs.contains("override")) prefs.getInt("override", 0) else null

    fun setOverride(id: Int?) {
        val e = prefs.edit()
        if (id == null) e.remove("override") else e.putInt("override", id)
        e.apply()
    }

    fun seal(): SealState = SealState(
        sealed = prefs.getBoolean("sealed", false),
        month = prefs.getString("seal_month", "") ?: "",
        passesUsed = prefs.getInt("seal_used", 0),
        passUntilMs = prefs.getLong("seal_until", 0L),
    )

    fun saveSeal(s: SealState) {
        prefs.edit()
            .putBoolean("sealed", s.sealed)
            .putString("seal_month", s.month)
            .putInt("seal_used", s.passesUsed)
            .putLong("seal_until", s.passUntilMs)
            .apply()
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

    private fun modeFrom(o: JSONObject) = Mode(
        id = o.getInt("id"),
        name = o.getString("name"),
        packages = strings(o.optJSONArray("packages")),
        capMinutes = o.optInt("cap", 0),
        grayscale = o.optBoolean("gray", false),
        delayPackages = strings(o.optJSONArray("delayPackages")),
        delaySeconds = o.optInt("delaySeconds", 0),
    )

    private fun strings(a: JSONArray?): Set<String> =
        if (a == null) emptySet() else (0 until a.length()).map { a.getString(it) }.toSet()

    private companion object {
        const val PREFS = "calm_modes"
    }
}
