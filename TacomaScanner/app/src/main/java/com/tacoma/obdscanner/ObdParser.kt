package com.tacoma.obdscanner

import java.util.Locale

/** Turns the adapter's text replies into numbers and trouble codes. */
object ObdParser {

    private val HEX = Regex("^[0-9A-F]+$")
    private val FRAME = Regex("^([0-9A-F]):([0-9A-F]+)$")

    /**
     * Splits reply lines into separate messages (one per answering computer), joining CAN
     * multi-frame replies, which the adapter prints as a byte-count line followed by "0:", "1:"...
     */
    fun messages(lines: List<String>): List<IntArray> {
        val result = mutableListOf<IntArray>()
        var multi: StringBuilder? = null
        var multiLen = 0

        fun flush() {
            val m = multi ?: return
            val bytes = toBytes(m.toString())
            result.add(if (multiLen in 1..bytes.size) bytes.copyOf(multiLen) else bytes)
            multi = null
            multiLen = 0
        }

        for (raw in lines) {
            val line = raw.replace(" ", "").uppercase(Locale.US)
            if (line.isEmpty()) continue

            val frame = FRAME.find(line)
            if (frame != null) {
                val index = frame.groupValues[1]
                val current = multi
                if (current == null || (index == "0" && current.isNotEmpty())) {
                    flush()
                    multi = StringBuilder()
                }
                multi!!.append(frame.groupValues[2])
                continue
            }

            if (!HEX.matches(line)) continue          // "NO DATA", "OK", "?" and so on

            if (line.length == 3) {                    // byte count before a multi-frame reply
                flush()
                multi = StringBuilder()
                multiLen = line.toInt(16)
                continue
            }

            flush()
            result.add(toBytes(line))
        }
        flush()
        return result
    }

    /** Data bytes of a Mode 01 reply for the given PID, or null if the truck didn't answer. */
    fun pidBytes(lines: List<String>, pid: Int): IntArray? {
        for (msg in messages(lines)) {
            if (msg.size >= 3 && msg[0] == 0x41 && msg[1] == pid) return msg.copyOfRange(2, msg.size)
        }
        return null
    }

    /**
     * Reads trouble codes from a Mode 03 (stored), 07 (pending) or 0A (permanent) reply.
     * [responseMode] is the request mode + 0x40, e.g. 0x43 for Mode 03.
     */
    fun parseDtcs(lines: List<String>, responseMode: Int, isCan: Boolean): List<String> {
        val codes = LinkedHashSet<String>()
        for (msg in messages(lines)) {
            if (msg.isEmpty() || msg[0] != responseMode) continue
            var i = 1
            var remaining = Int.MAX_VALUE
            if (isCan && i < msg.size) {             // CAN replies start with a code count
                remaining = msg[i]
                i++
            }
            while (i + 1 < msg.size && remaining > 0) {
                val a = msg[i]
                val b = msg[i + 1]
                i += 2
                if (a == 0 && b == 0) continue       // padding
                codes.add(decode(a, b))
                remaining--
            }
        }
        return codes.toList()
    }

    /** Two raw bytes to a code like "P0171". */
    fun decode(a: Int, b: Int): String {
        val letter = "PCBU"[(a shr 6) and 3]
        val first = (a shr 4) and 3
        val second = a and 0xF
        return String.format(Locale.US, "%c%d%X%02X", letter, first, second, b)
    }

    private fun toBytes(hex: String): IntArray {
        val n = hex.length / 2
        return IntArray(n) { hex.substring(it * 2, it * 2 + 2).toInt(16) }
    }
}
