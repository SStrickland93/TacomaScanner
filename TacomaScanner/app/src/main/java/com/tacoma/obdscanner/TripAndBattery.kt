package com.tacoma.obdscanner

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Trip distance, time and estimated fuel use. Fuel is worked out from the mass airflow (MAF)
 * reading: gasoline burns at about 14.7 g of air per g of fuel, and a US gallon weighs about 2,798 g.
 * That makes MPG an estimate (typically within about 10%), not a fuel-pump-accurate number.
 */
object TripStats {
    private const val AFR = 14.7
    private const val GRAMS_PER_GALLON = 2798.0

    @Volatile var distanceMi = 0.0
    @Volatile var fuelGal = 0.0
    @Volatile var driveSec = 0.0
    @Volatile var idleSec = 0.0
    @Volatile var maxMph = 0
    @Volatile var startedAt = 0L

    private var loaded = false
    private var lastSave = 0L

    @Synchronized
    fun load(ctx: Context) {
        if (loaded) return
        val p = Prefs.of(ctx)
        distanceMi = Double.fromBits(p.getLong("trip_dist", 0.0.toRawBits()))
        fuelGal = Double.fromBits(p.getLong("trip_fuel", 0.0.toRawBits()))
        driveSec = Double.fromBits(p.getLong("trip_drive", 0.0.toRawBits()))
        idleSec = Double.fromBits(p.getLong("trip_idle", 0.0.toRawBits()))
        maxMph = p.getInt("trip_max", 0)
        startedAt = p.getLong("trip_start", 0L)
        if (startedAt == 0L) startedAt = System.currentTimeMillis()
        loaded = true
    }

    /** Called with each live reading. [dtSec] is the time since the previous reading. */
    @Synchronized
    fun update(ctx: Context, mph: Int?, mafGs: Double?, rpm: Int?, dtSec: Double) {
        load(ctx)
        if (dtSec <= 0.0 || dtSec > 10.0) return          // skip gaps (reconnects etc.)
        if ((rpm ?: 0) < 300) return                        // engine not running
        val speed = mph ?: 0
        distanceMi += speed * dtSec / 3600.0
        if (mafGs != null) fuelGal += mafGs / AFR / GRAMS_PER_GALLON * dtSec
        driveSec += dtSec
        if (speed == 0) idleSec += dtSec
        if (speed > maxMph) maxMph = speed
        val now = System.currentTimeMillis()
        if (now - lastSave > 30_000) {
            save(ctx)
            lastSave = now
        }
    }

    fun averageMpg(): Double? = if (fuelGal > 0.02 && distanceMi > 0.3) distanceMi / fuelGal else null

    /** Instant MPG; null when stopped or there's no airflow reading. */
    fun instantMpg(mph: Int?, mafGs: Double?): Double? {
        if (mph == null || mafGs == null || mafGs < 0.5 || mph < 3) return null
        val galPerHour = mafGs / AFR / GRAMS_PER_GALLON * 3600.0
        return (mph / galPerHour).coerceAtMost(99.0)
    }

    @Synchronized
    fun save(ctx: Context) {
        if (!loaded) return
        Prefs.of(ctx).edit()
            .putLong("trip_dist", distanceMi.toRawBits())
            .putLong("trip_fuel", fuelGal.toRawBits())
            .putLong("trip_drive", driveSec.toRawBits())
            .putLong("trip_idle", idleSec.toRawBits())
            .putInt("trip_max", maxMph)
            .putLong("trip_start", startedAt)
            .apply()
    }

    @Synchronized
    fun reset(ctx: Context) {
        distanceMi = 0.0
        fuelGal = 0.0
        driveSec = 0.0
        idleSec = 0.0
        maxMph = 0
        startedAt = System.currentTimeMillis()
        loaded = true
        save(ctx)
    }
}

/**
 * Battery voltage history. Two kinds of reading are kept:
 *  - resting: ignition on, engine not yet started (shows the battery's state of charge)
 *  - charging: engine running for a minute (shows whether the alternator is charging)
 */
object BatteryLog {
    data class Entry(val time: Long, val volts: Double, val charging: Boolean)

    private const val KEY = "battery_log"
    private const val MAX = 200

    @Synchronized
    fun add(ctx: Context, volts: Double, charging: Boolean) {
        val arr = JSONArray(Prefs.of(ctx).getString(KEY, null) ?: "[]")
        arr.put(JSONObject().put("t", System.currentTimeMillis()).put("v", volts).put("c", charging))
        val trimmed = JSONArray()
        val start = maxOf(0, arr.length() - MAX)
        for (i in start until arr.length()) trimmed.put(arr.get(i))
        Prefs.of(ctx).edit().putString(KEY, trimmed.toString()).apply()
    }

    fun all(ctx: Context): List<Entry> {
        val arr = JSONArray(Prefs.of(ctx).getString(KEY, null) ?: "[]")
        val out = mutableListOf<Entry>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            out.add(Entry(o.optLong("t"), o.optDouble("v"), o.optBoolean("c")))
        }
        return out
    }

    fun clear(ctx: Context) {
        Prefs.of(ctx).edit().remove(KEY).apply()
    }

    fun restingVerdict(v: Double): String = when {
        v >= 12.6 -> "fully charged"
        v >= 12.4 -> "good"
        v >= 12.2 -> "getting weak, worth having it tested"
        else -> "low, charge it or have it tested soon"
    }

    fun chargingVerdict(v: Double): String = when {
        v > 15.0 -> "too high, the charging system may be overcharging"
        v >= 13.5 -> "charging normally"
        v >= 13.0 -> "a little low, keep an eye on it"
        else -> "low, the alternator may not be charging"
    }
}
