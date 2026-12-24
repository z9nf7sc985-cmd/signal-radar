package com.meidaswell.signalradar.scanner

import java.util.Locale

/**
 * v1.7.0: offline license-plate / VIN parsing from on-device OCR text, plus VIN check digit (ISO 3779 / NHTSA).
 */
object PlateVinParser {
    private val VIN_TRANSLIT = mapOf(
        'A' to 1, 'B' to 2, 'C' to 3, 'D' to 4, 'E' to 5, 'F' to 6, 'G' to 7, 'H' to 8,
        'J' to 1, 'K' to 2, 'L' to 3, 'M' to 4, 'N' to 5, 'P' to 7, 'R' to 9,
        'S' to 2, 'T' to 3, 'U' to 4, 'V' to 5, 'W' to 6, 'X' to 7, 'Y' to 8, 'Z' to 9
    )
    private val WEIGHTS = intArrayOf(8, 7, 6, 5, 4, 3, 2, 10, 0, 9, 8, 7, 6, 5, 4, 3, 2)

    private fun translit(c: Char): Int? = if (c.isDigit()) c - '0' else VIN_TRANSLIT[c]

    fun normalizeVin(raw: String): String =
        raw.uppercase(Locale.US).filter { it.isLetterOrDigit() }
            .replace('I', '1').replace('O', '0').replace('Q', '0')

    fun isVinFormat(vin: String): Boolean =
        vin.length == 17 && vin.all { translit(it) != null } && vin.none { it == 'I' || it == 'O' || it == 'Q' }

    /** Expected check digit for a 17-char VIN ('0'-'9' or 'X'), or null if malformed. */
    fun vinCheckDigit(vin: String): Char? {
        if (!isVinFormat(vin)) return null
        var sum = 0
        for (i in 0 until 17) {
            val v = translit(vin[i]) ?: return null
            sum += v * WEIGHTS[i]
        }
        val r = sum % 11
        return if (r == 10) 'X' else ('0' + r)
    }

    fun isValidVin(vin: String): Boolean {
        val c = vinCheckDigit(vin) ?: return false
        return vin[8] == c
    }

    data class ScanText(val vins: List<Pair<String, Boolean>>, val plates: List<String>)

    /** Finds VIN candidates (with validity) and plate candidates in OCR output lines. */
    fun parse(text: String): ScanText {
        val vins = LinkedHashMap<String, Boolean>()
        val plates = LinkedHashSet<String>()
        val lines = text.split('\n', '\r').map { it.trim() }.filter { it.isNotEmpty() }
        for (line in lines) {
            val compact = normalizeVin(line)
            if (compact.length >= 17) {
                for (i in 0..compact.length - 17) {
                    val cand = compact.substring(i, i + 17)
                    if (isVinFormat(cand) && cand.any { it.isDigit() } && cand.any { it.isLetter() }) {
                        vins[cand] = isValidVin(cand)
                    }
                }
            }
        }
        for (line in lines) {
            // Plates are usually one token group per line, 2-8 chars, letters+digits, sometimes a space/dash.
            val cleaned = line.uppercase(Locale.US).replace(Regex("[^A-Z0-9 -]"), " ").trim()
            val joined = cleaned.replace(" ", "").replace("-", "")
            if (joined.length in 2..8 && joined.any { it.isDigit() } && joined.all { it.isLetterOrDigit() } &&
                !joined.all { it.isDigit() && joined.length < 3 }
            ) {
                if (vins.keys.none { it.contains(joined) }) plates += joined
            }
            // Also consider individual tokens
            for (tok in cleaned.split(' ', '-')) {
                if (tok.length in 4..8 && tok.any { it.isDigit() } && tok.any { it.isLetter() } &&
                    vins.keys.none { it.contains(tok) }
                ) plates += tok
            }
        }
        return ScanText(vins.entries.map { it.key to it.value }.sortedByDescending { it.second }, plates.toList())
    }
}
