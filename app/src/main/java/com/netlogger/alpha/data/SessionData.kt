package com.netlogger.alpha.data

import com.google.gson.annotations.SerializedName
import java.util.UUID

/**
 * Complete session containing metadata, summary, and all measurements.
 * This is the final structure saved to file and eventually uploaded to server.
 */
data class SessionData(
    @SerializedName("session")
    val session: SessionInfo,

    @SerializedName("summary")
    val summary: SessionSummary,

    @SerializedName("measurements")
    val measurements: List<SessionMeasurement>
)

/**
 * Session metadata
 */
data class SessionInfo(
    @SerializedName("id")
    val id: String = UUID.randomUUID().toString(),

    @SerializedName("schema_version")
    val schemaVersion: Int = 1,

    @SerializedName("started_at")
    val startedAt: String,

    @SerializedName("ended_at")
    val endedAt: String,

    @SerializedName("interval_ms")
    val intervalMs: Long = 1000,

    @SerializedName("point_count")
    val pointCount: Int,

    @SerializedName("device")
    val device: DeviceInfo
)

/**
 * Computed summary statistics for the session
 */
data class SessionSummary(
    @SerializedName("duration_seconds")
    val durationSeconds: Long,

    @SerializedName("measurements_with_location")
    val measurementsWithLocation: Int,

    @SerializedName("operators")
    val operators: List<String>,

    @SerializedName("technologies")
    val technologies: List<String>,

    @SerializedName("lte_rsrp_min")
    val lteRsrpMin: Int?,

    @SerializedName("lte_rsrp_max")
    val lteRsrpMax: Int?,

    @SerializedName("lte_rsrp_avg")
    val lteRsrpAvg: Int?,

    @SerializedName("nr_ss_rsrp_min")
    val nrSsRsrpMin: Int?,

    @SerializedName("nr_ss_rsrp_max")
    val nrSsRsrpMax: Int?,

    @SerializedName("nr_ss_rsrp_avg")
    val nrSsRsrpAvg: Int?,

    @SerializedName("bounding_box")
    val boundingBox: BoundingBox?
)

/**
 * Geographic bounding box for the session
 */
data class BoundingBox(
    @SerializedName("min_lat")
    val minLat: Double,

    @SerializedName("max_lat")
    val maxLat: Double,

    @SerializedName("min_lon")
    val minLon: Double,

    @SerializedName("max_lon")
    val maxLon: Double
)

/**
 * Individual measurement point within a session.
 * Simplified structure for array storage - contains essential data only.
 */
data class SessionMeasurement(
    @SerializedName("ts")
    val timestamp: String,  // ISO format

    @SerializedName("loc")
    val location: SessionLocation?,

    @SerializedName("primary")
    val primary: PrimaryCellInfo?,

    @SerializedName("secondary")
    val secondary: List<SecondaryCellInfo> = emptyList(),

    @SerializedName("lte_n")
    val lteNeighbors: List<CompactLteNeighbor> = emptyList(),

    @SerializedName("lte_n_same_pci")
    val lteNeighborsSamePci: List<CompactLteNeighbor> = emptyList(),

    @SerializedName("nr_n")
    val nrNeighbors: List<CompactNrNeighbor> = emptyList()
)

/**
 * Simplified location for session measurements
 */
data class SessionLocation(
    @SerializedName("lat")
    val latitude: Double,

    @SerializedName("lon")
    val longitude: Double,

    @SerializedName("acc")
    val accuracy: Float
)

/**
 * Primary serving cell info (LTE or NR)
 */
data class PrimaryCellInfo(
    @SerializedName("tech")
    val technology: String,  // "LTE", "NR", "GSM", "WCDMA"

    @SerializedName("registered")
    val registered: Boolean,

    @SerializedName("mcc")
    val mcc: String?,

    @SerializedName("mnc")
    val mnc: String?,

    @SerializedName("operator")
    val operator: String?,

    // LTE-specific
    @SerializedName("eci")
    val eci: Long? = null,

    @SerializedName("pci")
    val pci: Int?,

    @SerializedName("tac")
    val tac: Int? = null,

    @SerializedName("earfcn")
    val earfcn: Int? = null,

    @SerializedName("band")
    val band: Int?,

    @SerializedName("bandwidth")
    val bandwidth: Int? = null,

    @SerializedName("rsrp")
    val rsrp: Int? = null,

    @SerializedName("rsrq")
    val rsrq: Int? = null,

    @SerializedName("sinr")
    val sinr: Int? = null,

    @SerializedName("ta")
    val timingAdvance: Int? = null,

    // NR-specific (used when tech is NR SA)
    @SerializedName("nci")
    val nci: Long? = null,

    @SerializedName("nrarfcn")
    val nrarfcn: Int? = null,

    @SerializedName("ss_rsrp")
    val ssRsrp: Int? = null,

    @SerializedName("ss_rsrq")
    val ssRsrq: Int? = null,

    @SerializedName("ss_sinr")
    val ssSinr: Int? = null
)

/**
 * Secondary cell info (LTE SCell or NR in NSA mode)
 */
data class SecondaryCellInfo(
    @SerializedName("tech")
    val technology: String,  // "LTE" or "NR"

    @SerializedName("pci")
    val pci: Int?,

    @SerializedName("band")
    val band: Int?,

    // LTE SCell
    @SerializedName("earfcn")
    val earfcn: Int? = null,

    @SerializedName("rsrp")
    val rsrp: Int? = null,

    @SerializedName("rsrq")
    val rsrq: Int? = null,

    @SerializedName("sinr")
    val sinr: Int? = null,

    // NR (NSA secondary)
    @SerializedName("nrarfcn")
    val nrarfcn: Int? = null,

    @SerializedName("ss_rsrp")
    val ssRsrp: Int? = null,

    @SerializedName("ss_rsrq")
    val ssRsrq: Int? = null,

    @SerializedName("ss_sinr")
    val ssSinr: Int? = null
)

/**
 * Live display data for continuous mode UI
 */
data class LiveDisplayData(
    val technology: String,
    val operator: String?,
    val isNrNsa: Boolean,

    // LTE metrics
    val lteRsrp: Int?,
    val lteRsrq: Int?,
    val lteSinr: Int?,
    val ltePci: Int?,
    val lteBand: Int?,

    // NR metrics (for NSA)
    val nrSsRsrp: Int?,
    val nrSsRsrq: Int?,
    val nrSsSinr: Int?,
    val nrPci: Int?,
    val nrBand: Int?,

    // Session stats
    val pointCount: Int,
    val elapsedSeconds: Long,
    val hasLocation: Boolean,
    val locationAccuracy: Float?
)

/**
 * Compact LTE neighbor cell - essential fields only for file size optimization
 */
data class CompactLteNeighbor(
    @SerializedName("pci")
    val pci: Int?,

    @SerializedName("earfcn")
    val earfcn: Int?,

    @SerializedName("band")
    val band: Int?,

    @SerializedName("rsrp")
    val rsrp: Int?,

    @SerializedName("rsrq")
    val rsrq: Int?,

    @SerializedName("rssi")
    val rssi: Int?
)

/**
 * Compact NR neighbor cell - essential fields only for file size optimization
 */
data class CompactNrNeighbor(
    @SerializedName("pci")
    val pci: Int?,

    @SerializedName("nrarfcn")
    val nrarfcn: Int?,

    @SerializedName("band")
    val band: Int?,

    @SerializedName("rsrp")
    val ssRsrp: Int?,

    @SerializedName("rsrq")
    val ssRsrq: Int?,

    @SerializedName("sinr")
    val ssSinr: Int?
)