package theeclecticdomain.lvarchiveplayer.core

/**
 * Release-facing support/contact configuration.
 *
 * Fill these in before a wider public release if you want direct destinations.
 * The UI handles blank values gracefully.
 */
object SupportConfig {
    const val WEBSITE_URL: String = "https://theeclecticdomain.online"
    const val FEEDBACK_EMAIL: String = ""
    const val FEEDBACK_LINK_URL: String = "https://github.com/TheEclecticDomain/LVArchivePlayer/issues?q=is%3Aissue+state%3Aopen"
    const val CASH_APP_CASHTAG: String = "\$TheEclecticDomain"
    const val PRIVACY_POLICY_URL: String = "https://theeclecticdomain.github.io/LVArchivePlayer/"

    fun normalizedCashAppCashtag(): String? {
        val raw = CASH_APP_CASHTAG.trim()
        if (raw.isBlank()) return null
        return if (raw.startsWith("$")) raw else "$" + raw
    }

    fun cashAppUrl(): String? = normalizedCashAppCashtag()?.let { "https://cash.app/" + it }
}
