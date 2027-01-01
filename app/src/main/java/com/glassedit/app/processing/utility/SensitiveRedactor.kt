package com.glassedit.app.processing.utility

/**
 * 100% offline regex matcher for auto-redacting sensitive information found by ML Kit OCR
 * inside Text Blur / Text Eraser.
 */
object SensitiveRedactor {

    private val PHONE_REGEX = Regex("""(?:\+?\d{1,3}[\s-]?)?(?:\(?0?\d{2,4}\)?[\s-]?)?\d{3}[\s-]?\d{3,4}""")
    private val EMAIL_REGEX = Regex("""[A-Za-z0-9._%+\-]+@[A-Za-z0-9.\-]+\.[A-Za-z]{2,}""")
    private val ID_OR_CARD_REGEX = Regex("""\b(?:\d{4}[\s-]?){3,4}\d{1,4}\b|\b\d{7,10}\b""")
    private val MPESA_REF_REGEX = Regex("""\b[A-Z]{2}\d[A-Z0-9]{7}\b""")

    fun findSensitiveTokens(
        text: String,
        redactPhones: Boolean = true,
        redactEmails: Boolean = true,
        redactIdsAndCards: Boolean = true,
        redactMpesaRefs: Boolean = true,
        customKeywords: String = "",
    ): List<String> {
        val matches = linkedSetOf<String>()
        if (redactPhones) {
            PHONE_REGEX.findAll(text).forEach { m ->
                val digits = m.value.count { it.isDigit() }
                if (digits >= 9) matches.add(m.value.trim())
            }
        }
        if (redactEmails) {
            EMAIL_REGEX.findAll(text).forEach { matches.add(it.value.trim()) }
        }
        if (redactIdsAndCards) {
            ID_OR_CARD_REGEX.findAll(text).forEach { matches.add(it.value.trim()) }
        }
        if (redactMpesaRefs) {
            MPESA_REF_REGEX.findAll(text).forEach { matches.add(it.value.trim()) }
        }
        customKeywords.split(',', ';', '\n')
            .map { it.trim() }
            .filter { it.length >= 2 }
            .forEach { matches.add(it) }
        return matches.toList()
    }
}
