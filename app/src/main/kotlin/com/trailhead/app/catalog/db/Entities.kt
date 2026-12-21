package com.trailhead.app.catalog.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** One trail of the offline catalog. Column names follow the catalog CSV. */
@Entity(
    tableName = "trails",
    indices = [
        Index(value = ["uid"], unique = true),
        Index(value = ["search_lat", "search_lon"]), // the radius search narrows to a rectangle with this
        Index(value = ["region"]),
    ],
)
data class TrailEntity(
    /** The row id. The full-text index points at it, so it must stay an integer primary key. */
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val uid: String,
    val region: String,
    @ColumnInfo(name = "trail_id") val trailId: String,
    val name: String,
    @ColumnInfo(name = "search_name") val searchName: String,
    @ColumnInfo(name = "length_miles") val lengthMiles: Double,
    @ColumnInfo(name = "search_lat") val lat: Double,
    @ColumnInfo(name = "search_lon") val lon: Double,
    val fclass: String,
    val hiking: Boolean,
    val ref: String?,
    @ColumnInfo(name = "osm_id") val osmId: Long?,
)

/** Which state files have been loaded, so a new file version is imported once and a state can be added by adding a file. */
@Entity(tableName = "catalog_regions")
data class RegionEntity(
    @PrimaryKey val region: String,
    val version: String,
    @ColumnInfo(name = "trail_count") val trailCount: Int,
    @ColumnInfo(name = "min_lat") val minLat: Double,
    @ColumnInfo(name = "min_lon") val minLon: Double,
    @ColumnInfo(name = "max_lat") val maxLat: Double,
    @ColumnInfo(name = "max_lon") val maxLon: Double,
    @ColumnInfo(name = "imported_at") val importedAt: Long,
    /** The geometry file version loaded for this region, if any. */
    @ColumnInfo(name = "geometry_version") val geometryVersion: String? = null,
    /** The links file version loaded for this region, if any. */
    @ColumnInfo(name = "links_version") val linksVersion: String? = null,
)

/**
 * A trail's lines. [polyline] holds every separate piece as an encoded polyline, pieces separated by a space; they are
 * not joined or ordered, because a trail is a network of pieces, not one path. The fit columns are the box to zoom to
 * (the cluster of pieces around the trail's search point), so a trail with pieces far apart is not zoomed out to the state.
 */
@Entity(tableName = "trail_geometry")
data class GeometryEntity(
    @PrimaryKey val uid: String,
    val polyline: String,
    val points: Int,
    @ColumnInfo(name = "fit_south") val fitSouth: Double? = null,
    @ColumnInfo(name = "fit_west") val fitWest: Double? = null,
    @ColumnInfo(name = "fit_north") val fitNorth: Double? = null,
    @ColumnInfo(name = "fit_east") val fitEast: Double? = null,
    /** How many separate places the pieces fall in (1 for most trails), and the largest distance between two of them. */
    val clusters: Int = 1,
    @ColumnInfo(name = "spread_miles") val spreadMiles: Double = 0.0,
)

/**
 * One place where [uid] meets [otherUid]: a point the two trails share (a junction). Each meeting is stored twice, once
 * from each trail's side, so one indexed lookup by trail gives all of its connections.
 */
@Entity(tableName = "trail_links", indices = [Index(value = ["uid"])])
data class TrailLinkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val uid: String,
    @ColumnInfo(name = "other_uid") val otherUid: String,
    val kind: String,
    val lat: Double,
    val lon: Double,
    /** How many shared points make up this place; many means the two trails run together for a stretch. */
    val shared: Int,
)
