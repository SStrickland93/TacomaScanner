package com.tacoma.obdscanner

import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.Uri
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.text.DateFormat
import java.util.Date
import java.util.Locale

@SuppressLint("MissingPermission", "SetTextI18n")
class MainActivity : Activity() {

    companion object {
        private val BG = Color.parseColor("#0E1013")
        private val CARD = Color.parseColor("#1C2024")
        private val GREY = Color.parseColor("#9AA3AD")
        private val RED = Color.parseColor("#FF6B5E")
        private val AMBER = Color.parseColor("#FFB347")
        private val GREEN = Color.parseColor("#5BD68A")
        private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
        private const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
        private const val REQ_START = 1
        private const val REQ_SCAN = 2
    }

    private lateinit var statusText: TextView
    private lateinit var milText: TextView
    private lateinit var coolantValue: TextView
    private lateinit var voltsValue: TextView
    private lateinit var speedValue: TextView
    private lateinit var rpmValue: TextView
    private lateinit var airflowValue: TextView
    private lateinit var mpgValue: TextView
    private lateinit var tripMpgValue: TextView
    private lateinit var tripMilesValue: TextView
    private lateinit var bannerText: TextView
    private lateinit var scanInfoText: TextView
    private lateinit var codesBox: LinearLayout

    private val listener: () -> Unit = { render() }
    private var discoveryReceiver: BroadcastReceiver? = null
    private var askedForAdapter = false

    // ---------------------------------------------------------------- lifecycle

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        TripStats.load(this)
        setContentView(buildUi())
        val missing = Perms.startupPermissions().filter { !Perms.granted(this, it) }
        if (missing.isNotEmpty()) requestPermissions(missing.toTypedArray(), REQ_START)
    }

    override fun onResume() {
        super.onResume()
        AppState.addListener(listener)
        render()
        startServiceIfReady()
    }

    override fun onPause() {
        AppState.removeListener(listener)
        super.onPause()
    }

    override fun onDestroy() {
        stopDiscovery()
        super.onDestroy()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        val allGranted = grantResults.isNotEmpty() && grantResults.all { it == PackageManager.PERMISSION_GRANTED }
        if (requestCode == REQ_SCAN && allGranted) searchForDevices()
        startServiceIfReady()
    }

    private fun startServiceIfReady() {
        if (!Perms.hasConnect(this)) {
            AppState.status = "Bluetooth permission needed. Tap Adapter to allow it."
            render()
            return
        }
        try {
            ObdService.start(this)
        } catch (e: Exception) {
            AppState.status = "Couldn't start scanning: ${e.message}"
            render()
        }
        if (Prefs.adapterAddress(this) == null && !askedForAdapter) {
            askedForAdapter = true
            chooseAdapter()
        }
    }

    // ---------------------------------------------------------------- layout

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun label(size: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
        textSize = size
        setTextColor(color)
        if (bold) typeface = Typeface.DEFAULT_BOLD
    }

    private fun rounded(color: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(14).toFloat()
    }

    private fun topMargin(v: Int) = LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(v) }

    private fun buildUi(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(16), dp(20), dp(24))
        }

        // Status line + check engine light
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        top.addView(TruckBadge(this), LinearLayout.LayoutParams(dp(130), dp(56)).apply { marginEnd = dp(14) })
        statusText = label(20f, GREY)
        top.addView(statusText, LinearLayout.LayoutParams(0, WRAP, 1f))
        milText = label(18f, Color.WHITE, true).apply { setPadding(dp(16), dp(8), dp(16), dp(8)) }
        top.addView(milText)
        root.addView(top)

        // Gauges
        val gauges = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        coolantValue = addGauge(gauges, "Coolant")
        voltsValue = addGauge(gauges, "Battery")
        speedValue = addGauge(gauges, "Speed")
        rpmValue = addGauge(gauges, "RPM")
        root.addView(gauges, topMargin(14))

        val gauges2 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        airflowValue = addGauge(gauges2, "Airflow")
        mpgValue = addGauge(gauges2, "MPG now")
        tripMpgValue = addGauge(gauges2, "Trip MPG")
        tripMilesValue = addGauge(gauges2, "Trip miles")
        root.addView(gauges2, topMargin(10))

        // Banner for alerts and messages (tap to dismiss)
        bannerText = label(19f, Color.BLACK, true).apply {
            background = rounded(AMBER)
            setPadding(dp(16), dp(12), dp(16), dp(12))
            visibility = View.GONE
            setOnClickListener {
                AppState.lastMessage = null
                render()
            }
        }
        root.addView(bannerText, topMargin(14))

        // Codes
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.BOTTOM
        }
        header.addView(label(24f, Color.WHITE, true).apply { text = "Trouble codes" }, LinearLayout.LayoutParams(0, WRAP, 1f))
        scanInfoText = label(15f, GREY)
        header.addView(scanInfoText)
        root.addView(header, topMargin(20))

        codesBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(codesBox, topMargin(4))

        // Buttons
        val buttons = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        addButton(buttons, "Adapter") { chooseAdapter() }
        addButton(buttons, "Check now") {
            AppState.scanRequested = true
            AppState.lastMessage = if (AppState.connected) null else "Not connected to the truck yet."
            render()
        }
        addButton(buttons, "Clear codes") { confirmClear() }
        addButton(buttons, "History") { showHistory() }
        root.addView(buttons, topMargin(20))

        val buttons2 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        addButton(buttons2, "Tilt") { startActivity(Intent(this, InclinometerActivity::class.java)) }
        addButton(buttons2, "Trip") { showTrip() }
        addButton(buttons2, "Battery") { showBattery() }
        addButton(buttons2, "Scanner") { openScanner() }.setOnLongClickListener {
            setUpScanner()
            true
        }
        root.addView(buttons2, topMargin(10))

        return ScrollView(this).apply {
            setBackgroundColor(BG)
            addView(root)
        }
    }

    private fun addGauge(parent: LinearLayout, name: String): TextView {
        val tile = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(CARD)
            setPadding(dp(16), dp(10), dp(16), dp(12))
        }
        tile.addView(label(15f, GREY).apply { text = name })
        val value = label(34f, Color.WHITE, true).apply { text = "--" }
        tile.addView(value)
        val lp = LinearLayout.LayoutParams(0, WRAP, 1f)
        if (parent.childCount > 0) lp.marginStart = dp(10)
        parent.addView(tile, lp)
        return value
    }

    private fun addButton(parent: LinearLayout, text: String, onClick: () -> Unit): Button {
        val b = Button(this).apply {
            this.text = text
            textSize = 18f
            setAllCaps(false)
            setOnClickListener { onClick() }
        }
        val lp = LinearLayout.LayoutParams(0, dp(64), 1f)
        if (parent.childCount > 0) lp.marginStart = dp(10)
        parent.addView(b, lp)
        return b
    }

    // ---------------------------------------------------------------- rendering

    private fun render() {
        statusText.text = AppState.status
        statusText.setTextColor(if (AppState.connected) GREEN else GREY)

        when (AppState.milOn) {
            true -> {
                milText.text = "CHECK ENGINE ON"
                milText.setTextColor(Color.WHITE)
                milText.background = rounded(RED)
            }
            false -> {
                milText.text = "Check engine off"
                milText.setTextColor(GREEN)
                milText.background = rounded(CARD)
            }
            null -> {
                milText.text = "Check engine: --"
                milText.setTextColor(GREY)
                milText.background = rounded(CARD)
            }
        }

        val live = AppState.live
        coolantValue.text = live.coolantF?.let { "$it°F" } ?: "--"
        coolantValue.setTextColor(if ((live.coolantF ?: 0) >= 230) RED else Color.WHITE)
        voltsValue.text = live.batteryVolts?.let { String.format(Locale.US, "%.1f V", it) } ?: "--"
        voltsValue.setTextColor(if (live.batteryVolts != null && live.batteryVolts < 12.0) AMBER else Color.WHITE)
        speedValue.text = live.speedMph?.let { "$it mph" } ?: "--"
        rpmValue.text = live.rpm?.toString() ?: "--"
        airflowValue.text = live.mafGs?.let { String.format(Locale.US, "%.1f g/s", it) } ?: "--"
        mpgValue.text = when {
            live.mpgNow != null -> String.format(Locale.US, "%.1f", live.mpgNow)
            live.speedMph == 0 && (live.rpm ?: 0) > 0 -> "Idle"
            else -> "--"
        }
        tripMpgValue.text = TripStats.averageMpg()?.let { String.format(Locale.US, "%.1f", it) } ?: "--"
        tripMilesValue.text = String.format(Locale.US, "%.1f", TripStats.distanceMi)

        val msg = AppState.lastMessage
        bannerText.visibility = if (msg == null) View.GONE else View.VISIBLE
        bannerText.text = msg ?: ""

        scanInfoText.text = if (AppState.lastScan == 0L) "" else
            "Last checked " + DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(AppState.lastScan))

        codesBox.removeAllViews()
        val codes = AppState.stored + AppState.pending
        when {
            !AppState.connected && codes.isEmpty() ->
                codesBox.addView(note("Waiting for the adapter. Make sure the truck is on and the adapter is plugged in.", GREY))
            AppState.lastScan == 0L ->
                codesBox.addView(note("Checking for codes…", GREY))
            codes.isEmpty() ->
                codesBox.addView(note("No trouble codes. Everything looks good.", GREEN))
            else -> codes.forEach { codesBox.addView(codeCard(it)) }
        }
    }

    private fun note(text: String, color: Int): View = label(20f, color).apply {
        this.text = text
        background = rounded(CARD)
        setPadding(dp(18), dp(16), dp(18), dp(16))
        layoutParams = topMargin(10)
    }

    private fun codeCard(d: Dtc): View {
        val info = DtcDatabase.explain(d.code)
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(CARD)
            setPadding(dp(18), dp(14), dp(18), dp(16))
            layoutParams = topMargin(10)
        }
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        head.addView(label(30f, if (d.pending) AMBER else RED, true).apply { text = d.code })
        head.addView(label(15f, GREY).apply {
            text = if (d.pending) "PENDING · seen once, not confirmed yet" else "STORED · confirmed fault"
            setPadding(dp(14), 0, 0, 0)
        })
        card.addView(head)
        card.addView(label(21f, Color.WHITE, true).apply {
            text = info.title
            setPadding(0, dp(4), 0, 0)
        })
        if (info.hint.isNotEmpty()) {
            card.addView(label(17f, GREY).apply {
                text = info.hint
                setPadding(0, dp(4), 0, 0)
            })
        }
        return card
    }

    // ---------------------------------------------------------------- clear codes / history

    private fun confirmClear() {
        if (!AppState.connected) {
            AppState.lastMessage = "Not connected to the truck yet."
            render()
            return
        }
        AlertDialog.Builder(this)
            .setTitle("Clear trouble codes?")
            .setMessage(
                "Only clear codes after fixing the problem.\n\n" +
                    "Clearing also resets the truck's emissions readiness monitors, so it may not pass an " +
                    "inspection until it has been driven for a few days.\n\n" +
                    "The truck must be stopped."
            )
            .setPositiveButton("Clear codes") { _, _ -> AppState.clearRequested = true }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showHistory() {
        val entries = CodeHistory.all(this)
        val fmt = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
        val text = if (entries.isEmpty()) "No codes recorded yet." else entries.joinToString("\n\n") {
            "${it.code}: ${DtcDatabase.explain(it.code).title}\n" +
                "First seen ${fmt.format(Date(it.firstSeen))}, last seen ${fmt.format(Date(it.lastSeen))}"
        }
        AlertDialog.Builder(this)
            .setTitle("Code history")
            .setMessage(text)
            .setPositiveButton("Close", null)
            .setNeutralButton("Erase history") { _, _ -> CodeHistory.clear(this) }
            .show()
    }

    // ---------------------------------------------------------------- trip and battery

    private fun duration(sec: Double): String {
        val total = sec.toLong()
        val h = total / 3600
        val m = (total % 3600) / 60
        return if (h > 0) "${h}h ${m}m" else "${m}m"
    }

    private fun showTrip() {
        TripStats.load(this)
        val fmt = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
        val avg = TripStats.averageMpg()
        val text = buildString {
            append("Since ${fmt.format(Date(TripStats.startedAt))}\n\n")
            append(String.format(Locale.US, "Distance: %.1f miles\n", TripStats.distanceMi))
            append("Engine running: ${duration(TripStats.driveSec)}\n")
            append("Idling: ${duration(TripStats.idleSec)}\n")
            append(String.format(Locale.US, "Fuel used: %.2f gallons (estimate)\n", TripStats.fuelGal))
            append("Average MPG: ${avg?.let { String.format(Locale.US, "%.1f", it) } ?: "not enough driving yet"}\n")
            append("Top speed: ${TripStats.maxMph} mph\n\n")
            append("MPG is estimated from the engine's airflow, so expect it to differ from a fill-up calculation by up to about 10%.")
        }
        AlertDialog.Builder(this)
            .setTitle("Trip")
            .setMessage(text)
            .setPositiveButton("Close", null)
            .setNeutralButton("Reset trip") { _, _ ->
                TripStats.reset(this)
                render()
            }
            .show()
    }

    private fun showBattery() {
        val entries = BatteryLog.all(this)
        val fmt = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
        val resting = entries.filter { !it.charging }
        val charging = entries.filter { it.charging }
        val text = buildString {
            if (resting.isNotEmpty()) {
                val last = resting.last()
                append(String.format(Locale.US, "Resting: %.1f V, %s\n", last.volts, BatteryLog.restingVerdict(last.volts)))
            } else {
                append("Resting: no reading yet\n")
            }
            if (charging.isNotEmpty()) {
                val last = charging.last()
                append(String.format(Locale.US, "Charging: %.1f V, %s\n", last.volts, BatteryLog.chargingVerdict(last.volts)))
            } else {
                append("Charging: no reading yet\n")
            }
            if (resting.size >= 6) {
                val recent = resting.takeLast(3).map { it.volts }.average()
                val earlier = resting.dropLast(3).takeLast(5).map { it.volts }.average()
                val change = recent - earlier
                append(
                    when {
                        change <= -0.15 -> String.format(Locale.US, "Trend: resting voltage has dropped %.2f V recently. The battery may be wearing out.\n", -change)
                        else -> "Trend: steady\n"
                    }
                )
            }
            append("\nTip: for a resting reading, turn the key to ON and wait for the green \"Connected\" status before starting the engine.\n")
            if (entries.isNotEmpty()) {
                append("\nRecent readings:\n")
                entries.takeLast(15).reversed().forEach {
                    append(String.format(Locale.US, "%s   %.1f V   %s\n", fmt.format(Date(it.time)), it.volts, if (it.charging) "charging" else "resting"))
                }
            }
        }
        AlertDialog.Builder(this)
            .setTitle("Battery health")
            .setMessage(text)
            .setPositiveButton("Close", null)
            .setNeutralButton("Erase history") { _, _ -> BatteryLog.clear(this) }
            .show()
    }

    // ---------------------------------------------------------------- police scanner shortcut

    private fun openScanner() {
        val prefs = Prefs.of(this)
        val pkg = prefs.getString("scanner_pkg", null)
        val url = prefs.getString("scanner_url", null)
        try {
            when {
                pkg != null -> {
                    val launch = packageManager.getLaunchIntentForPackage(pkg)
                    if (launch != null) startActivity(launch) else {
                        AppState.lastMessage = "That scanner app isn't installed anymore. Hold the Scanner button to pick another."
                        render()
                    }
                }
                url != null -> startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                else -> setUpScanner()
            }
        } catch (e: Exception) {
            AppState.lastMessage = "Couldn't open the scanner: ${e.message}"
            render()
        }
    }

    private fun setUpScanner() {
        AlertDialog.Builder(this)
            .setTitle("What should the Scanner button open?")
            .setItems(arrayOf("A scanner app installed on this unit", "A scanner feed web page (for example, Broadcastify)")) { _, which ->
                if (which == 0) pickScannerApp() else enterScannerUrl()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    @Suppress("DEPRECATION")
    private fun pickScannerApp() {
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = packageManager.queryIntentActivities(launcher, 0)
            .filter { it.activityInfo.packageName != packageName }
            .map { Pair(it.loadLabel(packageManager).toString(), it.activityInfo.packageName) }
            .distinctBy { it.second }
            .sortedBy { it.first.lowercase(Locale.US) }
        if (apps.isEmpty()) {
            AppState.lastMessage = "No other apps found on this unit."
            render()
            return
        }
        AlertDialog.Builder(this)
            .setTitle("Choose the scanner app")
            .setItems(apps.map { it.first }.toTypedArray()) { _, which ->
                Prefs.of(this).edit()
                    .putString("scanner_pkg", apps[which].second)
                    .remove("scanner_url")
                    .apply()
                AppState.lastMessage = "Scanner button set to ${apps[which].first}. Hold the button to change it."
                render()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun enterScannerUrl() {
        val input = EditText(this).apply {
            hint = "https://www.broadcastify.com/listen/feed/..."
            setText(Prefs.of(this@MainActivity).getString("scanner_url", ""))
            setSingleLine(true)
        }
        AlertDialog.Builder(this)
            .setTitle("Scanner feed web page")
            .setMessage("Paste the link to your local feed's page.")
            .setView(input)
            .setPositiveButton("Save") { _, _ ->
                var url = input.text.toString().trim()
                if (url.isEmpty()) return@setPositiveButton
                if (!url.startsWith("http://") && !url.startsWith("https://")) url = "https://$url"
                Prefs.of(this).edit()
                    .putString("scanner_url", url)
                    .remove("scanner_pkg")
                    .apply()
                AppState.lastMessage = "Scanner button set to your feed page. Hold the button to change it."
                render()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    // ---------------------------------------------------------------- choosing the adapter

    private fun bluetooth(): BluetoothAdapter? =
        (getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter

    private fun nameOf(d: BluetoothDevice): String {
        val name: String? = try {
            d.name
        } catch (e: SecurityException) {
            null
        }
        return name ?: "Unknown device"
    }

    private fun looksLikeObd(name: String): Boolean {
        val n = name.uppercase(Locale.US)
        return listOf("OBD", "ELM", "VLINK", "VEEPEAK", "BAFX", "SCAN").any { n.contains(it) }
    }

    private fun chooseAdapter() {
        if (!Perms.hasConnect(this)) {
            requestPermissions(Perms.startupPermissions().toTypedArray(), REQ_START)
            return
        }
        val bt = bluetooth()
        if (bt == null) {
            AppState.lastMessage = "This head unit doesn't report a Bluetooth radio."
            render()
            return
        }
        val bonded: List<BluetoothDevice> = try {
            bt.bondedDevices?.toList() ?: emptyList()
        } catch (e: SecurityException) {
            emptyList()
        }
        val paired = bonded.sortedByDescending { looksLikeObd(nameOf(it)) }

        val current = Prefs.adapterAddress(this)
        val labels = paired.map {
            val mark = if (it.address == current) "  ✓" else ""
            "${nameOf(it)}  (${it.address})$mark"
        } + "Search for a new adapter…"

        AlertDialog.Builder(this)
            .setTitle("Choose your OBD adapter")
            .setItems(labels.toTypedArray()) { _, which ->
                if (which == paired.size) searchForDevices() else selectDevice(paired[which])
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun selectDevice(d: BluetoothDevice) {
        stopDiscovery()
        val name = nameOf(d)
        Prefs.saveAdapter(this, d.address, name)
        AppState.lastMessage = "Adapter set to $name. Connecting…"
        render()
        ObdService.restart(this)
    }

    private fun searchForDevices() {
        if (!Perms.hasScan(this)) {
            requestPermissions(Perms.scanPermissions(), REQ_SCAN)
            return
        }
        val bt = bluetooth() ?: return
        stopDiscovery()

        val found = mutableListOf<BluetoothDevice>()
        val items = ArrayAdapter<String>(this, android.R.layout.select_dialog_item)
        val dialog = AlertDialog.Builder(this)
            .setTitle("Searching… press the adapter's pairing button if it has one")
            .setAdapter(items) { _, which -> selectDevice(found[which]) }
            .setNegativeButton("Cancel", null)
            .create()

        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                if (i.action != BluetoothDevice.ACTION_FOUND) return
                val d = deviceFrom(i) ?: return
                if (found.none { it.address == d.address }) {
                    found.add(d)
                    items.add("${nameOf(d)}  (${d.address})")
                }
            }
        }
        registerReceiver(receiver, IntentFilter(BluetoothDevice.ACTION_FOUND))
        discoveryReceiver = receiver
        dialog.setOnDismissListener { stopDiscovery() }
        dialog.show()
        try {
            bt.startDiscovery()
        } catch (e: SecurityException) {
            AppState.lastMessage = "Bluetooth search isn't allowed. Pair the adapter in the head unit's Bluetooth settings instead."
            render()
        }
    }

    @Suppress("DEPRECATION")
    private fun deviceFrom(i: Intent): BluetoothDevice? =
        if (Build.VERSION.SDK_INT >= 33) i.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
        else i.getParcelableExtra<BluetoothDevice>(BluetoothDevice.EXTRA_DEVICE)

    private fun stopDiscovery() {
        discoveryReceiver?.let {
            try {
                unregisterReceiver(it)
            } catch (e: IllegalArgumentException) {
            }
        }
        discoveryReceiver = null
        try {
            bluetooth()?.cancelDiscovery()
        } catch (e: SecurityException) {
        }
    }
}
