package com.trailhead.core.catalog

/** Orders catalog file versions such as "v2", "v2.1" and "v3" by their numbers, so v2.1 comes after v2 and before v3. */
object CatalogVersion {
    private val NUMBER = Regex("\\d+")

    fun parts(version: String): List<Int> = NUMBER.findAll(version).map { it.value.toIntOrNull() ?: 0 }.toList()

    /** Negative if [a] is older than [b], positive if newer, zero if the same ("v2" and "v2.0" are the same). */
    fun compare(a: String, b: String): Int {
        val pa = parts(a)
        val pb = parts(b)
        for (i in 0 until maxOf(pa.size, pb.size)) {
            val x = pa.getOrElse(i) { 0 }
            val y = pb.getOrElse(i) { 0 }
            if (x != y) return x.compareTo(y)
        }
        return 0
    }
}
