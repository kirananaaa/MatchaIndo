package com.example.machaindo.util

import java.text.NumberFormat
import java.util.Locale

object RupiahInputFormatter {
    private val integerFormat = NumberFormat.getIntegerInstance(Locale.forLanguageTag("id-ID"))

    fun format(amount: Long): String = integerFormat.format(amount)

    fun parse(input: String): Long? {
        val normalized = input.trim().replace(".", "").replace(" ", "")
        if (normalized.isEmpty() || normalized.any { it !in '0'..'9' }) return null
        return normalized.toLongOrNull()
    }
}
