package com.trailhead.app.catalog.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.SkipQueryVerification
import androidx.room.Transaction

@Dao
abstract class TrailDao {
    // ----- loading a catalog -----

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun insertAll(rows: List<TrailEntity>)

    @Query("DELETE FROM trails WHERE region = :region")
    abstract suspend fun deleteRegion(region: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun saveRegion(info: RegionEntity)

    @Query("SELECT * FROM catalog_regions")
    abstract suspend fun regions(): List<RegionEntity>

    /** Replaces one state's trails in a single transaction, so a failed import leaves the old data in place. */
    @Transaction
    open suspend fun replaceRegion(region: String, rows: List<TrailEntity>, info: RegionEntity) {
        deleteRegion(region)
        insertAll(rows)
        saveRegion(info)
    }

    /**
     * Rebuilds the full-text index from the trails table. The index is an "external content" table: it stores
     * only its search structure and reads the words from `trails`, so it must be rebuilt after trails change.
     * The verification is skipped because Room cannot see the FTS5 table, which is created by hand (see [FtsSql]).
     */
    @SkipQueryVerification
    @Query("INSERT INTO trail_fts(trail_fts) VALUES('rebuild')")
    abstract suspend fun rebuildSearchIndex()

    // ----- searching -----

    @Query("SELECT COUNT(*) FROM trails")
    abstract suspend fun count(): Int

    /** Trails whose point is inside a rectangle: an index range scan on latitude, then a filter on longitude. */
    @Query(
        "SELECT * FROM trails WHERE search_lat BETWEEN :south AND :north AND search_lon BETWEEN :west AND :east " +
            "AND (:hikingOnly = 0 OR hiking = 1)"
    )
    abstract suspend fun inBox(south: Double, west: Double, north: Double, east: Double, hikingOnly: Int): List<TrailEntity>

    /**
     * Full-text search, best match first. `bm25(trail_fts, 6.0, 1.0)` weighs a hit in the trail's real name six
     * times a hit in the generated search text. Skipped by Room's verifier for the same reason as above.
     */
    @SkipQueryVerification
    @Query(
        "SELECT t.* FROM trails t JOIN trail_fts ON trail_fts.rowid = t.id WHERE trail_fts MATCH :match " +
            "AND (:hikingOnly = 0 OR t.hiking = 1) ORDER BY bm25(trail_fts, 6.0, 1.0) LIMIT :limit"
    )
    abstract suspend fun fullTextSearch(match: String, hikingOnly: Int, limit: Int): List<TrailEntity>

    /** Every trail: only used if the full-text index turns out to be unavailable on a device. */
    @Query("SELECT * FROM trails WHERE (:hikingOnly = 0 OR hiking = 1)")
    abstract suspend fun all(hikingOnly: Int): List<TrailEntity>

    /** The generated search text of every trail, to build the spelling-correction vocabulary. */
    @Query("SELECT search_name FROM trails")
    abstract suspend fun searchNames(): List<String>

    // ----- geometry -----

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun insertGeometry(rows: List<GeometryEntity>)

    @Query("DELETE FROM trail_geometry WHERE uid LIKE :regionPrefix || ':%'")
    abstract suspend fun deleteGeometry(regionPrefix: String)

    @Query("SELECT * FROM trail_geometry WHERE uid = :uid")
    abstract suspend fun geometry(uid: String): GeometryEntity?

    /** 1 if the trail has lines, 0 if not, without reading them. */
    @Query("SELECT COUNT(*) FROM trail_geometry WHERE uid = :uid")
    abstract suspend fun geometryCount(uid: String): Int

    @Transaction
    open suspend fun replaceGeometry(region: String, rows: List<GeometryEntity>, info: RegionEntity) {
        deleteGeometry(region)
        insertGeometry(rows)
        saveRegion(info)
    }

    // ----- links between trails (shared junction points) -----

    @Insert
    abstract suspend fun insertLinks(rows: List<TrailLinkEntity>)

    @Query("DELETE FROM trail_links WHERE uid LIKE :regionPrefix || ':%'")
    abstract suspend fun deleteLinks(regionPrefix: String)

    @Transaction
    open suspend fun replaceLinks(region: String, rows: List<TrailLinkEntity>, info: RegionEntity) {
        deleteLinks(region)
        insertLinks(rows)
        saveRegion(info)
    }

    /** Every place this trail meets another one. */
    @Query("SELECT * FROM trail_links WHERE uid = :uid")
    abstract suspend fun linksOf(uid: String): List<TrailLinkEntity>

    @Query("SELECT * FROM trails WHERE uid IN (:uids)")
    abstract suspend fun trailsByUid(uids: List<String>): List<TrailEntity>

    @Query("SELECT * FROM trails WHERE uid LIKE :regionPrefix || ':%'")
    abstract suspend fun trailsOfRegion(regionPrefix: String): List<TrailEntity>

    @Query("UPDATE trails SET hiking = 1 WHERE uid IN (:uids)")
    abstract suspend fun markHiking(uids: List<String>)

    @Query("SELECT * FROM trails WHERE uid = :uid")
    abstract suspend fun trailByUid(uid: String): TrailEntity?

    /** Trails whose stored area (the box around their main cluster) overlaps a rectangle. About 7,500 rows: no index needed. */
    @Query(
        "SELECT t.* FROM trails t JOIN trail_geometry g ON g.uid = t.uid " +
            "WHERE g.fit_south <= :north AND g.fit_north >= :south AND g.fit_west <= :east AND g.fit_east >= :west " +
            "AND (:hikingOnly = 0 OR t.hiking = 1)"
    )
    abstract suspend fun trailsInBox(south: Double, west: Double, north: Double, east: Double, hikingOnly: Int): List<TrailEntity>

    @Query("SELECT * FROM trail_geometry WHERE uid IN (:uids)")
    abstract suspend fun geometriesFor(uids: List<String>): List<GeometryEntity>

    @Query("SELECT * FROM trails WHERE name = :name")
    abstract suspend fun trailsNamed(name: String): List<TrailEntity>
}
