package com.example.firebase

import java.util.Locale

sealed interface GmailVerificationResult {
    val normalizedEmail: String
    val message: String
    val isValid: Boolean
    val isError: Boolean

    data class Empty(
        override val normalizedEmail: String = "",
        override val message: String = "Enter a @gmail.com ID (verified live while typing)"
    ) : GmailVerificationResult {
        override val isValid: Boolean = false
        override val isError: Boolean = false
    }

    data class Incomplete(
        override val normalizedEmail: String,
        override val message: String
    ) : GmailVerificationResult {
        override val isValid: Boolean = false
        override val isError: Boolean = true
    }

    data class Invalid(
        override val normalizedEmail: String,
        override val message: String
    ) : GmailVerificationResult {
        override val isValid: Boolean = false
        override val isError: Boolean = true
    }

    data class Valid(
        override val normalizedEmail: String,
        override val message: String = "Verified Gmail ID (@gmail.com) • Available"
    ) : GmailVerificationResult {
        override val isValid: Boolean = true
        override val isError: Boolean = false
    }
}

object GmailValidator {
    private val GMAIL_LOCAL_REGEX = Regex("^[a-z0-9._%+\\-]+$")
    private val FULL_GMAIL_REGEX = Regex("^[a-z0-9._%+\\-]+@gmail\\.com$")
    private const val GMAIL_DOMAIN = "gmail.com"

    fun normalize(email: String): String = email.trim().lowercase(Locale.US)

    fun isValidGmailSyntax(email: String): Boolean {
        val clean = normalize(email)
        if (!FULL_GMAIL_REGEX.matches(clean)) return false
        val localPart = clean.substringBefore('@')
        if (localPart.length !in 3..64) return false
        if (localPart.startsWith('.') || localPart.endsWith('.') || localPart.contains("..")) return false
        return true
    }

    fun verifyWhileTyping(
        rawInput: String,
        existingEmails: Set<String> = emptySet(),
        duplicateLabel: String = "This Gmail ID is already registered.",
        blockedEmails: Set<String> = emptySet(),
        blockedLabel: String = "This Gmail ID cannot be assigned to this role."
    ): GmailVerificationResult {
        if (rawInput.isBlank()) return GmailVerificationResult.Empty()

        val trimmed = rawInput.trim()
        val normalized = trimmed.lowercase(Locale.US)

        if (trimmed.any { it.isWhitespace() }) {
            return GmailVerificationResult.Invalid(normalized, "Spaces are not allowed in a Gmail ID.")
        }

        val atCount = normalized.count { it == '@' }
        if (atCount == 0) {
            val localCandidate = normalized
            if (!GMAIL_LOCAL_REGEX.matches(localCandidate)) {
                return GmailVerificationResult.Invalid(normalized, "Only letters, digits, and . _ % + - allowed.")
            }
            return GmailVerificationResult.Incomplete(
                normalized,
                "Type '@' and 'gmail.com' to verify (e.g. $localCandidate@gmail.com)"
            )
        }

        if (atCount > 1) {
            return GmailVerificationResult.Invalid(normalized, "Gmail ID can contain only one '@'.")
        }

        val localPart = normalized.substringBefore('@')
        val domainPart = normalized.substringAfter('@')

        if (localPart.length < 3) {
            return GmailVerificationResult.Invalid(normalized, "Gmail username must be at least 3 characters.")
        }
        if (localPart.length > 64) {
            return GmailVerificationResult.Invalid(normalized, "Gmail username cannot exceed 64 characters.")
        }
        if (!GMAIL_LOCAL_REGEX.matches(localPart) ||
            localPart.startsWith('.') ||
            localPart.endsWith('.') ||
            localPart.contains("..")
        ) {
            return GmailVerificationResult.Invalid(
                normalized,
                "Invalid username before @gmail.com (no leading, trailing, or double dots)."
            )
        }

        if (domainPart.isEmpty() || (GMAIL_DOMAIN.startsWith(domainPart) && domainPart != GMAIL_DOMAIN)) {
            return GmailVerificationResult.Incomplete(
                normalized,
                "Completing domain: finish typing '@gmail.com'..."
            )
        }

        if (domainPart != GMAIL_DOMAIN) {
            return GmailVerificationResult.Invalid(
                normalized,
                "Only verified @gmail.com addresses are allowed."
            )
        }

        if (normalized == BillPulseRepository.SUPER_ADMIN_EMAIL) {
            return GmailVerificationResult.Invalid(
                normalized,
                "Reserved exclusively for the single Super Admin (${BillPulseRepository.SUPER_ADMIN_EMAIL})."
            )
        }

        val normalizedBlocked = blockedEmails.map { normalize(it) }.toSet()
        if (normalized in normalizedBlocked) {
            return GmailVerificationResult.Invalid(normalized, blockedLabel)
        }

        val normalizedExisting = existingEmails.map { normalize(it) }.toSet()
        if (normalized in normalizedExisting) {
            return GmailVerificationResult.Invalid(normalized, duplicateLabel)
        }

        return GmailVerificationResult.Valid(normalized)
    }
}
