package com.ngi.heynithin.agent

object SafetyGuard {

    /**
     * Banking, UPI, authenticator, and password-manager packages strictly blocked
     * from Accessibility screen reading or automated tapping.
     */
    private val blockedPackages = setOf(
        "com.google.android.apps.nbu.paisa.user", // Google Pay
        "com.phonepe.app",                        // PhonePe
        "net.one97.paytm",                        // Paytm
        "in.org.npci.upiapp",                     // BHIM
        "com.dreamplug.androidapp",               // CRED
        "com.sbi.lotusintouch",                   // YONO SBI
        "com.snapwork.hdfc",                      // HDFC Bank
        "com.csam.icici.bank.imobile",            // iMobile Pay
        "com.axis.mobile",                        // Axis Mobile
        "com.msf.kbank.mobile",                   // Kotak
        "com.canarabank.mobility",                // Canara ai1
        "com.whatsapp.payments",                  // WhatsApp Pay
        "com.google.android.apps.authenticator2", // Google Authenticator
        "com.azure.authenticator",                // Microsoft Authenticator
        "com.x8bit.bitwarden",                    // Bitwarden
        "com.onepassword.android",                // 1Password
        "keepass2android.keepass2android"         // KeePass
    )

    private val cardNumberRegex = Regex("\\b(?:\\d[ -]*?){13,19}\\b")
    private val aadhaarRegex = Regex("\\b\\d{4}[ -]?\\d{4}[ -]?\\d{4}\\b")
    private val panRegex = Regex("\\b[A-Z]{5}\\d{4}[A-Z]\\b")
    private val otpRegex = Regex("(?i)(otp|pin|cvv|passcode|verification code)[:\\s-]*\\d{4,8}")

    fun isPackageBlocked(packageName: String?): Boolean {
        if (packageName.isNullOrBlank()) return false
        return blockedPackages.any { packageName.startsWith(it) }
    }

    /**
     * Redacts sensitive numbers (OTPs, card numbers, Aadhaar, PAN) before any UI text is sent to an AI API.
     */
    fun redactSensitiveText(input: String): String {
        if (input.isBlank()) return input
        var safe = otpRegex.replace(input, "[REDACTED_OTP]")
        safe = cardNumberRegex.replace(safe, "[REDACTED_CARD]")
        safe = aadhaarRegex.replace(safe, "[REDACTED_ID]")
        safe = panRegex.replace(safe, "[REDACTED_PAN]")
        return safe
    }

    fun requiresExplicitConfirmation(actionText: String?): Boolean {
        val lower = actionText?.lowercase() ?: return false
        val riskyKeywords = listOf(
            "send", "pay", "transfer", "delete", "remove", "purchase",
            "buy now", "order", "uninstall", "factory reset", "confirm payment"
        )
        return riskyKeywords.any { lower.contains(it) }
    }
}
