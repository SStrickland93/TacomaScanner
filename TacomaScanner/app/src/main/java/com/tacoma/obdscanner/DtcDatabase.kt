package com.tacoma.obdscanner

data class DtcInfo(val title: String, val hint: String = "")

/**
 * Plain-English meanings for common generic (SAE) trouble codes. Codes that aren't listed
 * still get a description of which system they belong to.
 */
object DtcDatabase {

    private const val OIL = "Check the oil level first: low or dirty oil is a common cause. Otherwise the cam timing oil control valve or its wiring."
    private const val HEATER = "The sensor's built-in heater or its wiring has a fault. Usually the sensor needs replacing."
    private const val O2 = "Check the sensor's connector and wiring; the sensor may be worn out."
    private const val AF = "Often an aging air/fuel sensor, or a vacuum or exhaust leak."
    private const val EVAP_CAP = "Start with the gas cap: make sure it's tight (clicks) and the rubber seal isn't cracked."
    private const val THROTTLE = "Often a dirty or failing electronic throttle body. The truck may go into reduced-power mode."
    private const val TRANS = "Check the transmission fluid level and condition, then the solenoid and its wiring."
    private const val COMPUTER = "Check the battery, terminals and ground straps first. Otherwise the computer may need reprogramming or replacing."
    private const val NETWORK = "Modules stopped talking to each other. Check battery voltage and connectors; these can also appear after a weak battery or a jump-start."
    private const val SENSOR_WIRING = "Check the sensor's connector and wiring; the sensor may have failed."

    private val CODES: Map<String, DtcInfo> = HashMap<String, DtcInfo>().apply {
        fun add(code: String, title: String, hint: String = "") {
            put(code, DtcInfo(title, hint))
        }

        // Cam timing
        add("P0010", "Intake cam timing control circuit (bank 1)", SENSOR_WIRING)
        add("P0011", "Intake cam timing over-advanced (bank 1)", OIL)
        add("P0012", "Intake cam timing over-retarded (bank 1)", OIL)
        add("P0013", "Exhaust cam timing control circuit (bank 1)", SENSOR_WIRING)
        add("P0014", "Exhaust cam timing over-advanced (bank 1)", OIL)
        add("P0015", "Exhaust cam timing over-retarded (bank 1)", OIL)
        add("P0020", "Intake cam timing control circuit (bank 2)", SENSOR_WIRING)
        add("P0021", "Intake cam timing over-advanced (bank 2)", OIL)
        add("P0022", "Intake cam timing over-retarded (bank 2)", OIL)
        val corr = "Crankshaft and camshaft positions don't line up. Common causes: stretched timing chain, a cam or crank sensor, or the cam timing oil control valve."
        add("P0016", "Crank/cam position mismatch (bank 1, sensor A)", corr)
        add("P0017", "Crank/cam position mismatch (bank 1, sensor B)", corr)
        add("P0018", "Crank/cam position mismatch (bank 2, sensor A)", corr)
        add("P0019", "Crank/cam position mismatch (bank 2, sensor B)", corr)

        // Oxygen / air-fuel sensor heaters
        add("P0030", "Upstream oxygen sensor heater circuit (bank 1)", HEATER)
        add("P0031", "Upstream oxygen sensor heater circuit low (bank 1)", HEATER)
        add("P0032", "Upstream oxygen sensor heater circuit high (bank 1)", HEATER)
        add("P0037", "Downstream oxygen sensor heater circuit low (bank 1)", HEATER)
        add("P0038", "Downstream oxygen sensor heater circuit high (bank 1)", HEATER)
        add("P0050", "Upstream oxygen sensor heater circuit (bank 2)", HEATER)
        add("P0051", "Upstream oxygen sensor heater circuit low (bank 2)", HEATER)
        add("P0052", "Upstream oxygen sensor heater circuit high (bank 2)", HEATER)
        add("P0057", "Downstream oxygen sensor heater circuit low (bank 2)", HEATER)
        add("P0058", "Downstream oxygen sensor heater circuit high (bank 2)", HEATER)

        // Air metering
        val maf = "Common causes: dirty MAF sensor, an air leak between the sensor and the engine, or a clogged air filter. Cleaning the MAF with MAF-sensor cleaner often fixes it."
        add("P0100", "Mass airflow (MAF) sensor circuit", SENSOR_WIRING)
        add("P0101", "Mass airflow (MAF) sensor reading out of range", maf)
        add("P0102", "Mass airflow (MAF) sensor signal low", "Check that the MAF connector is plugged in and undamaged; the sensor may be dirty or failed.")
        add("P0103", "Mass airflow (MAF) sensor signal high", SENSOR_WIRING)
        add("P0106", "Manifold pressure (MAP) sensor reading out of range", "Check the sensor's vacuum hose and connector.")
        add("P0107", "Manifold pressure (MAP) sensor signal low", SENSOR_WIRING)
        add("P0108", "Manifold pressure (MAP) sensor signal high", SENSOR_WIRING)
        val iat = "On the Tacoma this sensor is built into the MAF sensor, so check the MAF connector."
        add("P0110", "Intake air temperature sensor circuit", iat)
        add("P0112", "Intake air temperature sensor signal low", iat)
        add("P0113", "Intake air temperature sensor signal high", iat)

        // Coolant temperature
        val ect = "Check the sensor connector. Watch the coolant gauge to make sure the engine isn't actually overheating."
        add("P0115", "Coolant temperature sensor circuit", ect)
        add("P0116", "Coolant temperature sensor reading out of range", ect)
        add("P0117", "Coolant temperature sensor signal low", ect)
        add("P0118", "Coolant temperature sensor signal high", ect)
        add("P0125", "Engine takes too long to warm up", "Common causes: thermostat stuck open or low coolant.")
        add("P0128", "Engine running cooler than it should", "Most often a thermostat stuck open; sometimes the coolant temperature sensor.")

        // Throttle position
        add("P0120", "Throttle position sensor A circuit", THROTTLE)
        add("P0121", "Throttle position sensor A out of range", THROTTLE)
        add("P0122", "Throttle position sensor A signal low", THROTTLE)
        add("P0123", "Throttle position sensor A signal high", THROTTLE)
        add("P0220", "Throttle position sensor B circuit", THROTTLE)
        add("P0222", "Throttle position sensor B signal low", THROTTLE)
        add("P0223", "Throttle position sensor B signal high", THROTTLE)
        add("P2102", "Throttle motor circuit low", THROTTLE)
        add("P2103", "Throttle motor circuit high", THROTTLE)
        add("P2118", "Throttle motor current out of range", THROTTLE)
        add("P2119", "Electronic throttle body performance problem", THROTTLE)
        add("P2135", "Throttle position sensors disagree", THROTTLE)

        // Oxygen sensors
        for ((bank, base) in listOf(1 to 130, 2 to 150)) {
            add("P0${base}", "Upstream oxygen sensor circuit (bank $bank)", O2)
            add("P0${base + 3}", "Upstream oxygen sensor slow to respond (bank $bank)", O2)
            add("P0${base + 4}", "Upstream oxygen sensor not responding (bank $bank)", O2)
            add("P0${base + 5}", "Upstream oxygen sensor heater circuit (bank $bank)", HEATER)
            add("P0${base + 6}", "Downstream oxygen sensor circuit (bank $bank)", O2)
            add("P0${base + 7}", "Downstream oxygen sensor voltage low (bank $bank)", O2 + " An exhaust leak near the sensor can also cause it.")
            add("P0${base + 8}", "Downstream oxygen sensor voltage high (bank $bank)", O2)
            add("P0${base + 11}", "Downstream oxygen sensor heater circuit (bank $bank)", HEATER)
        }
        add("P2195", "Upstream air/fuel sensor stuck lean (bank 1)", AF)
        add("P2196", "Upstream air/fuel sensor stuck rich (bank 1)", AF)
        add("P2197", "Upstream air/fuel sensor stuck lean (bank 2)", AF)
        add("P2198", "Upstream air/fuel sensor stuck rich (bank 2)", AF)
        add("P2A00", "Upstream air/fuel sensor reading out of range (bank 1)", AF)
        add("P2A03", "Upstream air/fuel sensor reading out of range (bank 2)", AF)

        // Fuel trim
        val lean = "Too much air or too little fuel. Common causes: vacuum leak, cracked intake boot, dirty MAF sensor, weak fuel pump or clogged injectors."
        val rich = "Too much fuel. Common causes: dirty MAF sensor, leaking injector, high fuel pressure or a faulty air/fuel sensor."
        add("P0171", "Engine running lean (bank 1)", lean)
        add("P0172", "Engine running rich (bank 1)", rich)
        add("P0174", "Engine running lean (bank 2)", lean)
        add("P0175", "Engine running rich (bank 2)", rich)
        val post = "Often an exhaust leak ahead of the downstream oxygen sensor, or an aging air/fuel sensor."
        add("P2096", "Fuel mixture lean after the catalytic converter (bank 1)", post)
        add("P2097", "Fuel mixture rich after the catalytic converter (bank 1)", post)
        add("P2098", "Fuel mixture lean after the catalytic converter (bank 2)", post)
        add("P2099", "Fuel mixture rich after the catalytic converter (bank 2)", post)

        // Injectors
        add("P0200", "Fuel injector circuit", SENSOR_WIRING)
        for (cyl in 1..6) {
            add("P020$cyl", "Fuel injector circuit, cylinder $cyl", "Check the injector's connector and wiring for that cylinder.")
        }

        // Temperature / overspeed
        add("P0217", "Engine overheating", "Pull over safely and let the engine cool. Only check the coolant level when the engine is cold.")
        add("P0219", "Engine over-revved", "The engine went past its maximum RPM, for example from a missed shift.")

        // Misfire and ignition
        add("P0300", "Random or multiple-cylinder misfire",
            "Common causes: worn spark plugs, an ignition coil, a vacuum leak or fuel delivery. If the check engine light is flashing, the misfire is severe: drive gently and get it checked soon.")
        for (cyl in 1..6) {
            add("P030$cyl", "Misfire in cylinder $cyl",
                "Common causes: the spark plug or ignition coil on that cylinder. Swapping the coil with another cylinder shows whether the misfire follows it.")
        }
        for (coil in 1..6) {
            add("P035$coil", "Ignition coil circuit, coil $coil", "Check the coil's connector, or swap the coil with another cylinder to test it.")
        }
        val knock = "Check the knock sensor wiring; the sensor itself may have failed."
        add("P0325", "Knock sensor circuit (bank 1)", knock)
        add("P0327", "Knock sensor signal low (bank 1)", knock)
        add("P0328", "Knock sensor signal high (bank 1)", knock)
        add("P0330", "Knock sensor circuit (bank 2)", knock)
        add("P0332", "Knock sensor signal low (bank 2)", knock)
        add("P0333", "Knock sensor signal high (bank 2)", knock)
        add("P0335", "Crankshaft position sensor circuit", "This can cause stalling or a no-start. Check the sensor and its wiring.")
        add("P0336", "Crankshaft position sensor signal out of range", "This can cause stalling or a no-start. Check the sensor and its wiring.")
        add("P0340", "Camshaft position sensor circuit (bank 1)", SENSOR_WIRING)
        add("P0345", "Camshaft position sensor circuit (bank 2)", SENSOR_WIRING)

        // Emissions
        val egr = "The EGR system feeds some exhaust back into the engine; carbon buildup in the EGR valve or passages is a common cause."
        add("P0400", "EGR (exhaust gas recirculation) flow problem", egr)
        add("P0401", "EGR flow too low", egr)
        add("P0402", "EGR flow too high", egr)
        val cat = "Usually an aging catalytic converter, but it can also be an oxygen sensor or an exhaust leak. Not urgent, but the truck may fail an emissions test."
        add("P0420", "Catalytic converter efficiency low (bank 1)", cat)
        add("P0430", "Catalytic converter efficiency low (bank 2)", cat)
        add("P0440", "Evaporative emissions (EVAP) system problem", EVAP_CAP)
        add("P0441", "EVAP purge flow incorrect", "Common cause: a sticking purge valve. " + EVAP_CAP)
        add("P0442", "Small EVAP leak detected", EVAP_CAP)
        add("P0443", "EVAP purge valve circuit", SENSOR_WIRING)
        add("P0446", "EVAP vent control circuit", SENSOR_WIRING)
        add("P0451", "EVAP fuel tank pressure sensor out of range", SENSOR_WIRING)
        add("P0452", "EVAP fuel tank pressure sensor signal low", SENSOR_WIRING)
        add("P0453", "EVAP fuel tank pressure sensor signal high", SENSOR_WIRING)
        add("P0455", "Large EVAP leak detected",
            "Most often a loose or missing gas cap. Tighten it until it clicks; the light usually goes out by itself after a few drives.")
        add("P0456", "Very small EVAP leak detected", EVAP_CAP + " Otherwise a cracked hose or the charcoal canister.")

        // Speed, idle, voltage
        add("P0500", "Vehicle speed sensor", SENSOR_WIRING)
        add("P0505", "Idle control system problem", "Common causes: dirty throttle body or a vacuum leak.")
        add("P0506", "Idle speed lower than expected", "Common causes: dirty throttle body or a vacuum leak.")
        add("P0507", "Idle speed higher than expected", "Common causes: a vacuum leak or a dirty throttle body.")
        val volts = "Check the battery, its terminals and the alternator. With the engine running, the battery gauge should read about 13.5 to 14.5 V."
        add("P0560", "System voltage problem", volts)
        add("P0562", "System voltage low", volts)
        add("P0563", "System voltage high", volts)

        // Engine computer
        add("P0600", "Communication problem inside the engine computer", COMPUTER)
        add("P0601", "Engine computer memory error", COMPUTER)
        add("P0604", "Engine computer RAM error", COMPUTER)
        add("P0606", "Engine computer processor fault", COMPUTER)
        add("P2610", "Engine computer internal timer fault", COMPUTER)

        // Transmission
        add("P0700", "Transmission computer reported a fault",
            "The transmission computer stored its own code. Look for a second code (P07xx) here, or have the transmission module scanned.")
        add("P0705", "Transmission range (gear position) sensor circuit", SENSOR_WIRING)
        add("P0710", "Transmission fluid temperature sensor circuit", SENSOR_WIRING)
        add("P0711", "Transmission fluid temperature sensor out of range", TRANS)
        add("P0712", "Transmission fluid temperature sensor signal low", SENSOR_WIRING)
        add("P0713", "Transmission fluid temperature sensor signal high", SENSOR_WIRING)
        add("P0715", "Transmission input speed sensor", SENSOR_WIRING)
        add("P0720", "Transmission output speed sensor", SENSOR_WIRING)
        add("P0740", "Torque converter clutch circuit", TRANS)
        add("P0741", "Torque converter clutch slipping or stuck off", TRANS)
        add("P0750", "Transmission shift solenoid A", TRANS)
        add("P0755", "Transmission shift solenoid B", TRANS)
        add("P0760", "Transmission shift solenoid C", TRANS)
        add("P0765", "Transmission shift solenoid D", TRANS)
        add("P0770", "Transmission shift solenoid E", TRANS)

        // Network
        add("U0001", "High-speed CAN network problem", NETWORK)
        add("U0073", "Module network communication turned off", NETWORK)
        add("U0100", "Lost communication with the engine computer", NETWORK)
        add("U0101", "Lost communication with the transmission computer", NETWORK)
        add("U0121", "Lost communication with the ABS module", NETWORK)
        add("U0140", "Lost communication with the body control module", NETWORK)
        add("U0155", "Lost communication with the instrument cluster", NETWORK)
    }

    fun explain(code: String): DtcInfo {
        CODES[code]?.let { return it }
        if (code.length < 5) return DtcInfo("Unknown code")

        val system = when (code[0]) {
            'C' -> "Chassis (ABS, traction control, steering)"
            'B' -> "Body (airbags, seats, lights, climate)"
            'U' -> "Network communication between modules"
            else -> powertrainArea(code[2])
        }
        val toyotaSpecific = when (code[0]) {
            'P' -> code[1] == '1' || (code[1] == '3' && code[2] in "0123")
            else -> code[1] == '1' || code[1] == '2'
        }
        val title = if (toyotaSpecific) "Toyota-specific code: $system" else "$system code"
        return DtcInfo(title, "This code isn't in the built-in list. Search \"$code Tacoma\" for details.")
    }

    private fun powertrainArea(c: Char): String = when (c) {
        '0', '1', '2' -> "Fuel and air metering"
        '3' -> "Ignition system or misfire"
        '4' -> "Emissions controls"
        '5' -> "Speed, idle or engine inputs"
        '6' -> "Engine computer or its outputs"
        '7', '8', '9' -> "Transmission"
        'A' -> "Hybrid system"
        else -> "Engine or transmission"
    }
}
