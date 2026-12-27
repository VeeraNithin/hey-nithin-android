package com.ngi.heynithin.agent

object SafetyGuard {

    private val blockedPackages = setOf(
        "com.google.android.apps.nbu.paisa.user",
        "com.phonepe.app",
        "net.one97.paytm",
        "in.org.npci.upiapp",
        "com.sbi.lotusintouch",
        "com.snapwork.hdfc",
        "com.csam.icici.bank.imobile",
        "com.axis.mobile",
        "com.msf.kbank.mobile",
        "com.whatsapp.payments",
        "com.x8bit.bitwarden",
        "com.onepassword.android"
    )

    fun isPackageBlocked(packageName: String?): Boolean {
        if (packageName.isNullOrBlank()) return false
        return blockedPackages.any { packageName.startsWith(it) }
    }

    fun requiresExplicitConfirmation(actionText: String?): Boolean {
        val lower = actionText?.lowercase() ?: return false
        val riskyKeywords = listOf("send", "pay", "transfer", "delete", "remove", "purchase", "buy now", "order")
        return riskyKeywords.any { lower.contains(it) }
    }
}
