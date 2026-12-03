package com.tacoma.obdscanner

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import java.io.IOException
import java.util.UUID
import kotlin.math.roundToInt

/**
 * Runs in the background (as a foreground service, so Android doesn't kill it) and keeps
 * talking to the OBD adapter: live gauges every 2 seconds, trouble codes every 30 seconds.
 */
@SuppressLint("MissingPermission")
class ObdService : Service() {

    companion object {
        private val SPP: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
        private const val CH_STATUS = "status"
        private const val CH_ALERTS = "alerts"
        private const val ID_STATUS = 1
        private const val LIVE_INTERVAL_MS = 2_000L
        private const val CODE_INTERVAL_MS = 30_000L
        private const val RETRY_MS = 8_000L

        fun start(ctx: Context) {
            val i = Intent(ctx, ObdService::class.java)
            if (Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(i) else ctx.startService(i)
        }

        fun restart(ctx: Context) {
            ctx.stopService(Intent(ctx, ObdService::class.java))
            start(ctx)
        }
    }

    @Volatile private var running = false
    @Volatile private var socket: BluetoothSocket? = null
    private var worker: Thread? = null
    private var nextAlertId = 100

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        createChannels()
        val n = statusNotification(AppState.status)
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(ID_STATUS, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
        } else {
            startForeground(ID_STATUS, n)
        }
        if (!running) {
            running = true
            worker = Thread({ loop() }, "obd-worker").apply {
                isDaemon = true
                start()
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        TripStats.save(this)
        running = false
        closeSocket()
        worker?.interrupt()
        AppState.connected = false
        AppState.status = "Stopped"
        AppState.changed()
        super.onDestroy()
    }

    // ---------------------------------------------------------------- main loop

    private fun loop() {
        while (running) {
            val address = Prefs.adapterAddress(this)
            if (address == null) {
                setStatus("Choose your OBD adapter", false)
                if (!pause(3_000)) break
                continue
            }
            try {
                setStatus("Connecting to ${Prefs.adapterName(this) ?: "adapter"}…", false)
                val elm = connect(address)
                setStatus("Talking to the truck…", false)
                elm.initialize()
                setStatus("Connected", true)
                monitor(elm)
            } catch (e: InterruptedException) {
                break
            } catch (e: Exception) {
                AppState.live = LiveData()
                setStatus("Not connected: ${e.message ?: "unknown error"}. Retrying…", false)
            } finally {
                closeSocket()
            }
            if (!pause(RETRY_MS)) break
        }
    }

    // Per-connection state for trip and battery tracking
    private var lastLiveAt = 0L
    private var restingChecked = false
    private var runningSince = 0L
    private var chargingLogged = false

    private fun monitor(elm: Elm327) {
        var lastCodeScan = 0L
        lastLiveAt = 0L
        restingChecked = false
        runningSince = 0L
        chargingLogged = false
        while (running) {
            if (AppState.clearRequested) {
                AppState.clearRequested = false
                clearCodes(elm)
                lastCodeScan = 0L
            }
            readLive(elm)
            val now = System.currentTimeMillis()
            if (AppState.scanRequested || now - lastCodeScan >= CODE_INTERVAL_MS) {
                AppState.scanRequested = false
                scanCodes(elm)
                lastCodeScan = now
            }
            AppState.changed()
            Thread.sleep(LIVE_INTERVAL_MS)
        }
    }

    // ---------------------------------------------------------------- OBD requests

    private fun readLive(elm: Elm327) {
        val coolantC = ObdParser.pidBytes(elm.query("0105"), 0x05)?.get(0)?.minus(40)
        val speedKph = ObdParser.pidBytes(elm.query("010D"), 0x0D)?.get(0)
        val rpmBytes = ObdParser.pidBytes(elm.query("010C"), 0x0C)
        val rpm = if (rpmBytes != null && rpmBytes.size >= 2) (rpmBytes[0] * 256 + rpmBytes[1]) / 4 else null
        val mafBytes = ObdParser.pidBytes(elm.query("0110"), 0x10)
        val maf = if (mafBytes != null && mafBytes.size >= 2) (mafBytes[0] * 256 + mafBytes[1]) / 100.0 else null
        val volts = elm.batteryVolts()
        val mph = speedKph?.let { (it * 0.621371).roundToInt() }

        // Trip stats use the real time between readings.
        val now = System.currentTimeMillis()
        if (lastLiveAt != 0L) TripStats.update(this, mph, maf, rpm, (now - lastLiveAt) / 1000.0)
        lastLiveAt = now

        logBattery(volts, rpm, now)

        AppState.live = LiveData(
            coolantF = coolantC?.let { (it * 9.0 / 5.0 + 32).roundToInt() },
            batteryVolts = volts,
            speedMph = mph,
            rpm = rpm,
            mafGs = maf,
            mpgNow = TripStats.instantMpg(mph, maf),
        )
    }

    private fun logBattery(volts: Double?, rpm: Int?, now: Long) {
        if (volts == null || rpm == null) return
        // Resting: the first reading of a connection, if the engine hasn't been started yet.
        if (!restingChecked) {
            restingChecked = true
            if (rpm == 0) BatteryLog.add(this, volts, charging = false)
        }
        // Charging: once per drive, after the engine has run for a minute.
        if (rpm > 500) {
            if (runningSince == 0L) runningSince = now
            if (!chargingLogged && now - runningSince > 60_000) {
                BatteryLog.add(this, volts, charging = true)
                chargingLogged = true
            }
        } else {
            runningSince = 0L
        }
    }

    private fun scanCodes(elm: Elm327) {
        val status = ObdParser.pidBytes(elm.query("0101"), 0x01)
        val stored = ObdParser.parseDtcs(elm.query("03"), 0x43, elm.isCan)
        val pending = ObdParser.parseDtcs(elm.query("07"), 0x47, elm.isCan).filter { it !in stored }

        AppState.milOn = status?.let { (it[0] and 0x80) != 0 }
        AppState.stored = stored.map { Dtc(it, pending = false) }
        AppState.pending = pending.map { Dtc(it, pending = true) }
        AppState.lastScan = System.currentTimeMillis()

        val current = (stored + pending).toSet()
        val known = Prefs.lastActive(this)
        CodeHistory.record(this, current)
        for (code in current - known) alertNewCode(code, code in pending)
        Prefs.setLastActive(this, current)
    }

    private fun clearCodes(elm: Elm327) {
        val speed = ObdParser.pidBytes(elm.query("010D"), 0x0D)?.get(0)
        if (speed == null || speed > 0) {
            AppState.lastMessage = "Stop the truck before clearing codes."
            AppState.changed()
            return
        }
        val reply = elm.query("04", 10_000)
        val ok = ObdParser.messages(reply).any { it.isNotEmpty() && it[0] == 0x44 }
        AppState.lastMessage =
            if (ok) "Codes cleared. If the problem isn't fixed, they'll come back."
            else "The truck didn't accept the clear command. Try with the ignition on and the engine off."
        if (ok) Prefs.setLastActive(this, emptySet())
        AppState.changed()
    }

    // ---------------------------------------------------------------- Bluetooth

    private fun connect(address: String): Elm327 {
        val manager = getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
        val adapter = manager.adapter ?: throw IOException("this unit has no Bluetooth")
        if (!adapter.isEnabled) throw IOException("Bluetooth is turned off")
        val device: BluetoothDevice = adapter.getRemoteDevice(address)
        try {
            adapter.cancelDiscovery()
        } catch (e: SecurityException) {
            // Not allowed without the scan permission; harmless to skip.
        }

        // Some head units only accept one of these, so try each in turn.
        val attempts = listOf<() -> BluetoothSocket>(
            { device.createRfcommSocketToServiceRecord(SPP) },
            { device.createInsecureRfcommSocketToServiceRecord(SPP) },
            {
                device.javaClass.getMethod("createRfcommSocket", Int::class.javaPrimitiveType)
                    .invoke(device, 1) as BluetoothSocket
            },
        )
        var lastError: Exception? = null
        for (make in attempts) {
            var s: BluetoothSocket? = null
            try {
                s = make()
                s.connect()
                socket = s
                return Elm327(s)
            } catch (e: Exception) {
                lastError = e
                try {
                    s?.close()
                } catch (ignored: IOException) {
                }
            }
        }
        throw IOException("couldn't reach the adapter. Is it plugged in?", lastError)
    }

    private fun closeSocket() {
        try {
            socket?.close()
        } catch (e: IOException) {
        }
        socket = null
    }

    // ---------------------------------------------------------------- notifications

    private fun setStatus(text: String, connected: Boolean) {
        AppState.status = text
        AppState.connected = connected
        AppState.changed()
        getSystemService(NotificationManager::class.java)?.notify(ID_STATUS, statusNotification(text))
    }

    private fun alertNewCode(code: String, pending: Boolean) {
        val info = DtcDatabase.explain(code)
        val title = if (pending) "Pending code $code" else "New code $code"
        AppState.lastMessage = "$title: ${info.title}"
        val body = if (info.hint.isEmpty()) info.title else info.title + "\n" + info.hint
        val b = builder(CH_ALERTS)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle(title)
            .setContentText(info.title)
            .setStyle(Notification.BigTextStyle().bigText(body))
            .setContentIntent(openApp())
            .setAutoCancel(true)
        legacyHighPriority(b)
        try {
            getSystemService(NotificationManager::class.java)?.notify(nextAlertId++, b.build())
        } catch (e: SecurityException) {
            // Notifications not allowed; the in-app banner still shows it.
        }
    }

    private fun statusNotification(text: String): Notification =
        builder(CH_STATUS)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle("Tacoma Scanner")
            .setContentText(text)
            .setOngoing(true)
            .setContentIntent(openApp())
            .build()

    private fun openApp(): PendingIntent {
        val i = Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        return PendingIntent.getActivity(this, 0, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    private fun createChannels() {
        if (Build.VERSION.SDK_INT < 26) return
        val nm = getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(
            NotificationChannel(CH_STATUS, "Connection status", NotificationManager.IMPORTANCE_LOW)
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_ALERTS, "New trouble codes", NotificationManager.IMPORTANCE_HIGH)
        )
    }

    @Suppress("DEPRECATION")
    private fun builder(channel: String): Notification.Builder =
        if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, channel) else Notification.Builder(this)

    @Suppress("DEPRECATION")
    private fun legacyHighPriority(b: Notification.Builder) {
        if (Build.VERSION.SDK_INT < 26) {
            b.setPriority(Notification.PRIORITY_HIGH)
            b.setDefaults(Notification.DEFAULT_ALL)
        }
    }

    private fun pause(ms: Long): Boolean =
        try {
            Thread.sleep(ms)
            running
        } catch (e: InterruptedException) {
            false
        }
}

/** Starts scanning automatically when the head unit boots, once an adapter has been chosen. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (Prefs.adapterAddress(context) == null || !Perms.hasConnect(context)) return
        try {
            ObdService.start(context)
        } catch (e: Exception) {
            // Some systems block starting services at boot; the app starts it when opened.
        }
    }
}
