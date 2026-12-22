package com.example.stopper.data

/** Fest eingebaute Basislisten. */
object BuiltinLists {
    val pornDomains = setOf(
        "pornhub.com", "xvideos.com", "xnxx.com", "xhamster.com",
        "redtube.com", "youporn.com", "spankbang.com", "eporner.com",
        "chaturbate.com", "stripchat.com", "bongacams.com", "onlyfans.com",
        "rule34.xxx", "nhentai.net", "hanime.tv"
    )

    val gamblingDomains = setOf(
        "tipico.de", "tipico.com", "bet365.com", "bet365.de",
        "stake.com", "stake.bet", "bwin.de", "bwin.com",
        "betway.de", "betway.com", "oddset.de", "interwetten.de",
        "winamax.de", "pokerstars.de", "pokerstars.com", "roobet.com",
        "rollbit.com", "bc.game", "draftkings.com", "fanduel.com",
        "wunderino.de", "lapalingo.de", "drueckglueck.de"
    )

    val gamblingApps = setOf(
        "com.tipico.sports",
        "com.bet365Wrapper.Bet365_Application",
        "com.bwin.sports",
        "com.betway.sports",
        "com.pokerstars.eu"
    )

    val pornKeywords = listOf(
        "porn", "porno", "pornos", "pornhub", "xvideos", "xnxx", "xhamster", "onlyfans", "hentai", "chaturbate"
    )

    val gamblingKeywords = listOf(
        "gambling", "glücksspiel", "online casino", "sportwetten",
        "slots echtgeld", "live wetten", "freispiele ohne einzahlung"
    )
}
