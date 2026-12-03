package com.lucafilippi.panelpath.data

import java.util.Locale

enum class Universe(val label: String, internal val publisherQuery: String, internal val gcdPublisherId: Int) {
    MARVEL("Marvel", "Marvel", 78),
    DC("DC", "DC", 54)
}

internal fun publisherUniverse(name: String?): Universe? =
    when (name?.trim()?.lowercase(Locale.ROOT)?.replace(Regex("\\s+"), " ")) {
        "marvel", "marvel comics", "marvel uk", "marvel knights", "marvel max",
        "marvel comics group", "timely comics", "epic comics" -> Universe.MARVEL
        "dc", "dc comics", "dc entertainment", "detective comics, inc.", "detective comics inc.",
        "national comics publications", "national periodical publications", "national allied publications",
        "vertigo", "dc vertigo", "wildstorm", "wildstorm productions", "dc black label",
        "milestone media", "dc zoom", "dc ink", "johnny dc", "tangent comics" -> Universe.DC
        else -> null
    }

internal fun CatalogIssue.belongsTo(universe: Universe): Boolean {
    val publishers = listOfNotNull(publisher, series?.publisher)
    return publishers.isNotEmpty() && publishers.all { publisherUniverse(it.name) == universe }
}
