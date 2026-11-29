package com.example.util

object PhoneNormalizer {

    /**
     * Normalizes a raw phone number.
     * - Strips spaces, dashes, parentheses, dots.
     * - Preserves leading '+' international format.
     * - Converts '00' international prefix to '+'.
     * - When [defaultPlus91] is true:
     *   - 10-digit numbers starting with 6..9 (or any 10 digits) become +91XXXXXXXXXX
     *   - 11-digit numbers starting with 0 become +91XXXXXXXXXX
     *   - 12-digit numbers starting with 91 become +91XXXXXXXXXX
     */
    fun normalize(raw: String, defaultPlus91: Boolean = true): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""

        val hasPlus = trimmed.startsWith("+")
        val digits = buildString {
            for (ch in trimmed) {
                if (ch.isDigit()) append(ch)
            }
        }
        if (digits.isEmpty()) return ""

        if (hasPlus) {
            return "+$digits"
        }
        if (trimmed.startsWith("00") && digits.length > 4) {
            return "+${digits.drop(2)}"
        }

        if (defaultPlus91) {
            return when {
                digits.length == 10 -> "+91$digits"
                digits.length == 11 && digits.startsWith("0") -> "+91${digits.drop(1)}"
                digits.length == 12 && digits.startsWith("91") -> "+$digits"
                else -> "+$digits"
            }
        }

        return if (digits.length >= 11) "+$digits" else digits
    }

    fun isValidPhone(normalized: String): Boolean {
        val digits = normalized.count { it.isDigit() }
        return digits in 7..15
    }

    /**
     * WhatsApp JID expects digits only (country code + subscriber number, no '+' or spaces).
     */
    fun toWhatsAppDigits(phone: String, defaultPlus91: Boolean = true): String {
        val norm = normalize(phone, defaultPlus91)
        return norm.filter { it.isDigit() }
    }
}
