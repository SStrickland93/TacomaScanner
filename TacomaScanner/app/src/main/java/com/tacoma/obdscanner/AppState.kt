package com.tacoma.obdscanner

import android.Manifest
import android.content.Context
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import org.json.JSONObject

data class Dtc(val code: String, val pending: Boolean)

data class LiveData(
    val coolantF: Int? = null,
    val batteryVolts: Double? = null,
    val speedMph: Int? = null,
    val rpm: Int? = null,
    val mafGs: Double? = null,
    val mpgNow: Double? = null,
)

/** Shared between the background service (which writes) and the screen (which reads). */
object AppState {
    @Volatile var status: String = "Starting…"
    @Volatile var connected: Boolean = false
    @Volatile var milOn: Boolean? = null
    @Volatile var stored: List<Dtc> = emptyList()
    @Volatile var pending: List<Dtc> = emptyList()
    @Volatile var live: LiveData = LiveData()
    @Volatile var lastScan: Long = 0L
    @Volatile var lastMessage: String? = null

    @Volatile var clearRequested = false
    @Volatile var scanRequested = false

    private val main = Handler(Looper.getMainLooper())
    private val listeners = mutableListOf<() -> Unit>()

    fun addListener(l: () -> Unit) = synchronized(listeners) { listeners.add(l) }
    fun removeListener(l: () -> Unit) = synchronized(listeners) { listeners.remove(l) }

    fun changed() {
        main.post {
            val copy = synchronized(listeners) { listeners.toList() }
            copy.forEach { it() }
        }
    }
}

object Prefs {
    fun of(ctx: Context): SharedPreferences = ctx.getSharedPreferences("scanner", Context.MODE_PRIVATE)

    fun adapterAddress(ctx: Context): String? = of(ctx).getString("adapter_address", null)
    fun adapterName(ctx: Context): String? = of(ctx).getString("adapter_name", null)

    fun saveAdapter(ctx: Context, address: String, name: String) {
        of(ctx).edit().putString("adapter_address", address).putString("adapter_name", name).apply()
    }

    /** Codes that were active at the last check, so we only alert on codes that are new. */
    fun lastActive(ctx: Context): Set<String> =
        of(ctx).getStringSet("last_active", null)?.toSet() ?: emptySet()

    fun setLastActive(ctx: Context, codes: Set<String>) {
        of(ctx).edit().putStringSet("last_active", HashSet(codes)).apply()
    }
}

object CodeHistory {
    data class Entry(val code: String, val firstSeen: Long, val lastSeen: Long)

    private const val KEY = "history"

    fun record(ctx: Context, codes: Collection<String>) {
        if (codes.isEmpty()) return
        val prefs = Prefs.of(ctx)
        val json = JSONObject(prefs.getString(KEY, null) ?: "{}")
        val now = System.currentTimeMillis()
        for (c in codes) {
            val entry = json.optJSONObject(c) ?: JSONObject().put("first", now)
            entry.put("last", now)
            json.put(c, entry)
        }
        prefs.edit().putString(KEY, json.toString()).apply()
    }

    fun all(ctx: Context): List<Entry> {
        val json = JSONObject(Prefs.of(ctx).getString(KEY, null) ?: "{}")
        val out = mutableListOf<Entry>()
        val keys = json.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val e = json.optJSONObject(k) ?: continue
            out.add(Entry(k, e.optLong("first"), e.optLong("last")))
        }
        return out.sortedByDescending { it.lastSeen }
    }

    fun clear(ctx: Context) {
        Prefs.of(ctx).edit().remove(KEY).apply()
    }
}

object Perms {
    fun granted(ctx: Context, p: String) = ctx.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED

    fun hasConnect(ctx: Context) =
        Build.VERSION.SDK_INT < 31 || granted(ctx, Manifest.permission.BLUETOOTH_CONNECT)

    fun scanPermissions(): Array<String> =
        if (Build.VERSION.SDK_INT >= 31) arrayOf(Manifest.permission.BLUETOOTH_SCAN)
        else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)

    fun hasScan(ctx: Context) = scanPermissions().all { granted(ctx, it) }

    fun startupPermissions(): List<String> {
        val list = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= 31) list.add(Manifest.permission.BLUETOOTH_CONNECT)
        if (Build.VERSION.SDK_INT >= 33) list.add(Manifest.permission.POST_NOTIFICATIONS)
        return list
    }
}
