package com.example.stopper.engine

/** Bekannte Browser samt View-IDs, über die sich Adressleiste und Inkognito-Modus erkennen lassen. */
object BrowserCatalog {

    private val chromium = listOf(
        "app.vanadium.browser",
        "org.cromite.cromite",
        "org.bromite.bromite",
        "org.chromium.chrome",
        "com.android.chrome",
        "com.chrome.beta",
        "com.chrome.dev",
        "com.chrome.canary",
        "com.brave.browser",
        "com.brave.browser_beta",
        "com.brave.browser_nightly",
        "com.kiwibrowser.browser",
        "com.vivaldi.browser",
        "com.microsoft.emmx",
        "com.microsoft.emmx.beta"
    )

    private val gecko = listOf(
        "org.mozilla.firefox",
        "org.mozilla.firefox_beta",
        "org.mozilla.fenix",
        "org.mozilla.fennec_fdroid",
        "org.mozilla.focus",
        "org.mozilla.klar",
        "org.ironfoxoss.ironfox",
        "us.spotco.fennec_dos",
        "io.github.forkmaintainers.iceraven",
        "net.waterfox.android.release"
    )

    private val others = mapOf(
        "com.sec.android.app.sbrowser" to listOf("location_bar_edit_text"),
        "com.sec.android.app.sbrowser.beta" to listOf("location_bar_edit_text"),
        "com.opera.browser" to listOf("url_field"),
        "com.opera.mini.native" to listOf("url_field"),
        "com.duckduckgo.mobile.android" to listOf("omnibarTextInput")
    )

    private val chromiumUrlIds = listOf("url_bar")
    private val geckoUrlIds = listOf(
        "mozac_browser_toolbar_url_view",
        "mozac_browser_toolbar_edit_url_view",
        "url_bar",
        "display_url"
    )
    private val incognitoIds = listOf(
        "incognito_badge",
        "location_bar_incognito_badge",
        "new_tab_incognito_container",
        "private_session_description",
        "privateSessionDescription"
    )

    private val urlBarIds: Map<String, List<String>> = buildMap {
        chromium.forEach { pkg -> put(pkg, chromiumUrlIds.map { "$pkg:id/$it" }) }
        gecko.forEach { pkg -> put(pkg, geckoUrlIds.map { "$pkg:id/$it" }) }
        others.forEach { (pkg, ids) -> put(pkg, ids.map { "$pkg:id/$it" }) }
    }

    val packages: Set<String> get() = urlBarIds.keys

    fun urlBarIdsFor(pkg: String): List<String> = urlBarIds[pkg].orEmpty()

    fun incognitoIdsFor(pkg: String): List<String> = incognitoIds.map { "$pkg:id/$it" }

    /** Teilstrings von View-IDs, die auf eine Adressleiste hindeuten (für unbekannte Layouts). */
    private val urlBarIdHints = listOf(
        "url_bar", "url_view", "edit_url", "url_field", "omnibar", "location_bar",
        "address_bar", "addressbar", "display_url", "toolbar_url"
    )

    fun looksLikeUrlBarId(viewId: String): Boolean =
        urlBarIdHints.any { viewId.contains(it, ignoreCase = true) }

    /**
     * Nur eindeutige Sätze der Inkognito-Startseite. Kurze Begriffe wie „Inkognito-Tab“ stehen auch im
     * normalen Browser-Menü und würden dort fälschlich auslösen.
     */
    private val incognitoPhrases = listOf(
        "you've gone incognito",
        "you’ve gone incognito",
        "du bist jetzt im inkognitomodus",
        "du bist jetzt im inkognito-modus",
        "sie sind jetzt im inkognitomodus",
        "sie sind jetzt im inkognito-modus",
        "disable private browsing",
        "privaten modus deaktivieren",
        "privates surfen deaktivieren"
    )

    fun isIncognitoPhrase(text: String): Boolean =
        incognitoPhrases.any { text.contains(it, ignoreCase = true) }
}
