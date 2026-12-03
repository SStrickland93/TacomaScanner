package com.tacoma.obdscanner

import android.bluetooth.BluetoothSocket
import java.io.IOException

/**
 * Talks to an ELM327-compatible OBD adapter (OBDLink MX+, etc.) over a Bluetooth serial socket.
 * Every command is sent as text followed by a carriage return; the adapter answers and then
 * prints a '>' prompt when it is ready for the next command.
 */
class Elm327(socket: BluetoothSocket) {

    private val input = socket.inputStream
    private val output = socket.outputStream

    /** True when the truck talks CAN (every 2008+ vehicle in the US, including the 2019 Tacoma). */
    var isCan = true
        private set

    var protocol = "?"
        private set

    fun initialize() {
        raw("ATZ", 5000)          // reset the adapter
        Thread.sleep(500)
        raw("ATE0", 3000)         // no echo
        raw("ATL0", 3000)         // no extra line feeds
        raw("ATS0", 3000)         // no spaces between bytes
        raw("ATH0", 3000)         // no CAN headers
        raw("ATAT1", 3000)        // adaptive timing (faster replies)
        raw("ATSP0", 3000)        // detect the protocol automatically

        // The first real request makes the adapter find the truck's protocol.
        val reply = lines(raw("0100", 15000))
        if (reply.any { it.contains("UNABLE TO CONNECT") || it.contains("NO DATA") || it.contains("ERROR") }) {
            throw IOException("Truck isn't answering. Is the ignition on?")
        }
        protocol = lines(raw("ATDPN", 3000)).lastOrNull()?.removePrefix("A") ?: "?"
        isCan = protocol in setOf("6", "7", "8", "9", "A", "B", "C")
    }

    /** Sends an OBD request and returns the reply lines. Throws if the truck stopped answering. */
    fun query(cmd: String, timeoutMs: Long = 5000): List<String> {
        val result = lines(raw(cmd, timeoutMs))
        if (result.any {
                it.contains("UNABLE TO CONNECT") || it.contains("CAN ERROR") ||
                    it.contains("BUS ERROR") || it.contains("BUS BUSY")
            }
        ) {
            throw IOException("Lost contact with the truck")
        }
        return result
    }

    /** Battery voltage measured by the adapter at the OBD port. */
    fun batteryVolts(): Double? {
        val text = lines(raw("ATRV", 3000)).joinToString(" ")
        return Regex("(\\d+(?:\\.\\d+)?)\\s*V").find(text)?.groupValues?.get(1)?.toDoubleOrNull()
    }

    private fun lines(text: String): List<String> =
        text.split('\r', '\n')
            .map { it.trim() }
            .filter { it.isNotEmpty() && it != "SEARCHING..." && !it.startsWith("BUS INIT") }

    private fun raw(cmd: String, timeoutMs: Long): String {
        while (input.available() > 0) input.read()   // throw away anything left over
        output.write("$cmd\r".toByteArray(Charsets.US_ASCII))
        output.flush()

        val sb = StringBuilder()
        val deadline = System.currentTimeMillis() + timeoutMs
        while (true) {
            if (input.available() > 0) {
                val b = input.read()
                if (b < 0) throw IOException("Adapter disconnected")
                if (b == '>'.code) return sb.toString()
                if (b != 0) sb.append(b.toChar())
            } else {
                if (System.currentTimeMillis() > deadline) throw IOException("Adapter stopped responding")
                Thread.sleep(10)
            }
        }
    }
}
