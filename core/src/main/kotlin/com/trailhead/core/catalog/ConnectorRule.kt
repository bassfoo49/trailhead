package com.trailhead.core.catalog

/**
 * A name alone can mislead: "McEnry Bridge" and "Airport Escalator" contain words that usually mean city structures,
 * but they are parts of trail networks. A record hidden only because of such a word, which shares a mapped junction
 * with a trail that is a hiking trail by its own name, is treated as a hiking trail. One with no such junction (a road
 * bridge, a station's escalator) stays hidden. Roads hidden for any other reason are never changed.
 */
object ConnectorRule {
    /**
     * The ids (uid) of the hidden records to treat as hiking trails. One pass only: a promoted record does not go on
     * to promote its neighbours.
     */
    fun promoted(records: List<TrailRecord>, links: List<LinkRow>): Set<String> {
        val byId = records.associateBy { it.trailId }
        val result = HashSet<String>()
        for (link in links) {
            val a = byId[link.trailA] ?: continue
            val b = byId[link.trailB] ?: continue
            if (b.hiking && !a.hiking && TrailClassifier.hiddenOnlyByUrbanWord(a.name, a.fclass)) result += a.uid
            if (a.hiking && !b.hiking && TrailClassifier.hiddenOnlyByUrbanWord(b.name, b.fclass)) result += b.uid
        }
        return result
    }
}
