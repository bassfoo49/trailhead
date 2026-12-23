package com.trailhead.core.catalog

/**
 * The catalog holds every named footpath and track in the state, and nearly half of them are forest roads,
 * streets and city walkways. This tells hiking trails from those, by name and OpenStreetMap class, so searches can
 * hide the rest by default. Nothing is deleted: the rows are kept and can be shown with "Include roads".
 */
object TrailClassifier {
    private val ROAD_START = Regex(
        "^(forest road|forest service road|national forest development road|nf[- ]?\\d|fr\\s?\\d|fs\\s?\\d|road \\d|" +
            "county road|state route|sr \\d|us \\d|i-\\d|bureau of indian affairs|bia road|bpa)",
        RegexOption.IGNORE_CASE,
    )
    private val HIKE_WORDS = Regex(
        "\\b(trail|trails|trailhead|path|loop|nordic|ski|hiking|greenway|footpath|boardwalk|trace|traverse|climb|summit|nature walk)\\b",
        RegexOption.IGNORE_CASE,
    )
    private val URBAN = Regex(
        "\\b(station|mezzanine|platform|stairs?|steps|stairway|crosswalk|sidewalk|plaza|elevator|escalator|ramp|entrance|exit|" +
            "pedestrian|corridor|overpass|underpass|garage|concourse|terminal|alley|skybridge|walkway|bike lane|parking|bridge)\\b",
        RegexOption.IGNORE_CASE,
    )
    private const val DIRECTION = "(north|south|east|west|northeast|northwest|southeast|southwest|[nsew]{1,2})"
    private val ROAD_END = Regex(
        "\\b(road|rd|street|st|avenue|ave|drive|dr|lane|ln|way|boulevard|blvd|court|ct|place|pl|highway|hwy|circle|cir|" +
            "parkway|pkwy|terrace|ter|alley|freeway)\\b\\.?(\\s+$DIRECTION)?(\\s+#?\\d+[a-z]?)?\\s*$",
        RegexOption.IGNORE_CASE,
    )
    private val ROAD_CODE = Regex("^[a-z]{0,4}[- ]?\\d[\\d\\-./ ]*$", RegexOption.IGNORE_CASE)
    private val TRAILY_TRACK = Regex(
        "\\b(lake|peak|ridge|falls|summit|view|lookout|point|canyon|meadow|mountain|mount|mt|butte|pass|basin|climb)\\b",
        RegexOption.IGNORE_CASE,
    )

    /** A name with no real content ("'", "-"), which is not worth keeping. */
    fun isJunk(name: String): Boolean = name.count { it.isLetterOrDigit() } < 2

    /**
     * True when the only reason to hide this name is a word that usually means a city structure (bridge, stairs, ramp,
     * exit and so on). Such a record may really be part of a trail; see [ConnectorRule].
     */
    fun hiddenOnlyByUrbanWord(name: String, fclass: String): Boolean {
        val n = name.trim()
        if (!URBAN.containsMatchIn(n) || isHiking(n, fclass)) return false
        if (isJunk(n) || ROAD_START.containsMatchIn(n)) return false
        return !ROAD_END.containsMatchIn(n) && !ROAD_CODE.matches(n)
    }

    fun isHiking(name: String, fclass: String): Boolean {
        val n = name.trim()
        return when {
            isJunk(n) -> false
            ROAD_START.containsMatchIn(n) -> false
            HIKE_WORDS.containsMatchIn(n) -> true // "Rim Drive Trail" is a trail
            URBAN.containsMatchIn(n) -> false
            ROAD_END.containsMatchIn(n) -> false
            ROAD_CODE.matches(n) -> false // "92-9", "C-9110"
            fclass.trim().equals("track", ignoreCase = true) && !TRAILY_TRACK.containsMatchIn(n) -> false
            else -> true
        }
    }
}
