package com.example.data.model

object CompetitionCatalog {
    val all: List<CompetitionInfo> = listOf(
        // Europe Top
        CompetitionInfo("eng.1", "Premier League", "EPL", "England", CompetitionRegion.EUROPE_TOP),
        CompetitionInfo("esp.1", "LaLiga", "LAL", "Spain", CompetitionRegion.EUROPE_TOP),
        CompetitionInfo("ita.1", "Serie A", "SER", "Italy", CompetitionRegion.EUROPE_TOP),
        CompetitionInfo("ger.1", "Bundesliga", "BUN", "Germany", CompetitionRegion.EUROPE_TOP),
        CompetitionInfo("fra.1", "Ligue 1", "L1", "France", CompetitionRegion.EUROPE_TOP),
        CompetitionInfo("ned.1", "Eredivisie", "ERE", "Netherlands", CompetitionRegion.EUROPE_TOP),
        CompetitionInfo("por.1", "Primeira Liga", "PPL", "Portugal", CompetitionRegion.EUROPE_TOP),
        CompetitionInfo("tur.1", "Süper Lig", "TSL", "Turkey", CompetitionRegion.EUROPE_TOP),

        // Lower Divisions
        CompetitionInfo("eng.2", "EFL Championship", "CHA", "England", CompetitionRegion.EUROPE_LOWER),
        CompetitionInfo("eng.3", "EFL League One", "L1E", "England", CompetitionRegion.EUROPE_LOWER),
        CompetitionInfo("ger.2", "2. Bundesliga", "B2", "Germany", CompetitionRegion.EUROPE_LOWER),
        CompetitionInfo("esp.2", "LaLiga 2", "LL2", "Spain", CompetitionRegion.EUROPE_LOWER),
        CompetitionInfo("ita.2", "Serie B", "SEB", "Italy", CompetitionRegion.EUROPE_LOWER),

        // African Football
        CompetitionInfo("caf.champions", "CAF Champions League", "CCL", "Africa", CompetitionRegion.AFRICA, isCupOrIntl = true),
        CompetitionInfo("caf.nations", "Africa Cup of Nations", "AFCON", "Africa", CompetitionRegion.AFRICA, isCupOrIntl = true),
        CompetitionInfo("rsa.1", "Betway Premiership", "PSL", "South Africa", CompetitionRegion.AFRICA),
        CompetitionInfo("egy.1", "Egyptian Premier League", "EGY", "Egypt", CompetitionRegion.AFRICA),
        CompetitionInfo("mar.1", "Botola Pro", "MAR", "Morocco", CompetitionRegion.AFRICA),
        CompetitionInfo("nga.1", "NPFL", "NGA", "Nigeria", CompetitionRegion.AFRICA),

        // International & Continental
        CompetitionInfo("uefa.champions", "UEFA Champions League", "UCL", "Europe", CompetitionRegion.INTERNATIONAL, isCupOrIntl = true),
        CompetitionInfo("uefa.europa", "UEFA Europa League", "UEL", "Europe", CompetitionRegion.INTERNATIONAL, isCupOrIntl = true),
        CompetitionInfo("uefa.europa.conf", "UEFA Conference League", "UECL", "Europe", CompetitionRegion.INTERNATIONAL, isCupOrIntl = true),
        CompetitionInfo("conmebol.libertadores", "Copa Libertadores", "LIB", "South America", CompetitionRegion.INTERNATIONAL, isCupOrIntl = true),
        CompetitionInfo("fifa.world", "FIFA World Cup Qual.", "WCQ", "Global", CompetitionRegion.INTERNATIONAL, isCupOrIntl = true),

        // Americas & Asia
        CompetitionInfo("usa.1", "Major League Soccer", "MLS", "USA", CompetitionRegion.AMERICAS_ASIA),
        CompetitionInfo("bra.1", "Brasileirão Série A", "BRA", "Brazil", CompetitionRegion.AMERICAS_ASIA),
        CompetitionInfo("arg.1", "Liga Profesional", "ARG", "Argentina", CompetitionRegion.AMERICAS_ASIA),
        CompetitionInfo("mex.1", "Liga MX", "LMX", "Mexico", CompetitionRegion.AMERICAS_ASIA),
        CompetitionInfo("ksa.1", "Saudi Pro League", "SPL", "Saudi Arabia", CompetitionRegion.AMERICAS_ASIA),
        CompetitionInfo("jpn.1", "J1 League", "J1", "Japan", CompetitionRegion.AMERICAS_ASIA),

        // Women's Football
        CompetitionInfo("eng.w.1", "Women's Super League", "WSL", "England", CompetitionRegion.WOMENS),
        CompetitionInfo("usa.nwsl", "NWSL", "NWSL", "USA", CompetitionRegion.WOMENS),
        CompetitionInfo("uefa.wchampions", "UEFA Women's CL", "UWCL", "Europe", CompetitionRegion.WOMENS, isCupOrIntl = true)
    )

    // Curated default batch for fast initial sync on budget Android phones
    val coreSyncSlugs: List<String> = listOf(
        "eng.1",
        "esp.1",
        "ita.1",
        "ger.1",
        "fra.1",
        "uefa.champions",
        "eng.2",
        "caf.champions",
        "rsa.1",
        "usa.1",
        "eng.w.1",
        "usa.nwsl"
    )

    fun bySlug(slug: String): CompetitionInfo? = all.firstOrNull { it.slug == slug }

    fun byRegion(region: CompetitionRegion): List<CompetitionInfo> =
        if (region == CompetitionRegion.ALL) all else all.filter { it.region == region }
}
