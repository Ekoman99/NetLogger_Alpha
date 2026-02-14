package com.netlogger.alpha.data

import com.google.gson.annotations.SerializedName
import java.util.UUID

/**
 * Complete measurement snapshot containing all network and location data
 */
data class MeasurementData(
    @SerializedName("measurement_id")
    val measurementId: String = UUID.randomUUID().toString(),
    
    @SerializedName("timestamp")
    val timestamp: Long = System.currentTimeMillis(),
    
    @SerializedName("timestamp_iso")
    val timestampIso: String = java.time.Instant.ofEpochMilli(System.currentTimeMillis()).toString(),
    
    @SerializedName("device_info")
    val deviceInfo: DeviceInfo,
    
    @SerializedName("location")
    val location: LocationData?,
    
    @SerializedName("network_type")
    val networkType: NetworkTypeInfo,
    
    @SerializedName("lte_cells")
    val lteCells: LteCellCollection,
    
    @SerializedName("nr_cells")
    val nrCells: NrCellCollection,
    
    @SerializedName("gsm_cells")
    val gsmCells: List<GsmCellData> = emptyList(),
    
    @SerializedName("wcdma_cells")
    val wcdmaCells: List<WcdmaCellData> = emptyList(),
    
    @SerializedName("raw_cell_count")
    val rawCellCount: Int = 0
)

/**
 * Device information
 */
data class DeviceInfo(
    @SerializedName("manufacturer")
    val manufacturer: String = android.os.Build.MANUFACTURER,
    
    @SerializedName("model")
    val model: String = android.os.Build.MODEL,
    
    @SerializedName("android_version")
    val androidVersion: String = android.os.Build.VERSION.RELEASE,
    
    @SerializedName("sdk_version")
    val sdkVersion: Int = android.os.Build.VERSION.SDK_INT,
    
    @SerializedName("radio_version")
    val radioVersion: String? = android.os.Build.getRadioVersion()
)

/**
 * GPS/Network location data
 */
data class LocationData(
    @SerializedName("latitude")
    val latitude: Double,
    
    @SerializedName("longitude")
    val longitude: Double,
    
    @SerializedName("altitude")
    val altitude: Double?,
    
    @SerializedName("accuracy")
    val accuracy: Float,
    
    @SerializedName("speed")
    val speed: Float?,
    
    @SerializedName("bearing")
    val bearing: Float?,
    
    @SerializedName("provider")
    val provider: String?,
    
    @SerializedName("timestamp")
    val locationTimestamp: Long
)

/**
 * Network type and technology information
 */
data class NetworkTypeInfo(
    @SerializedName("display_name")
    val displayName: String,  // "LTE", "LTE-A", "NR NSA", "NR SA", etc.
    
    @SerializedName("technology")
    val technology: String,   // Raw technology string
    
    @SerializedName("is_nr_available")
    val isNrAvailable: Boolean = false,
    
    @SerializedName("is_lte_ca")
    val isLteCa: Boolean = false,
    
    @SerializedName("is_nr_nsa")
    val isNrNsa: Boolean = false,
    
    @SerializedName("is_nr_sa")
    val isNrSa: Boolean = false,
    
    @SerializedName("nr_nsa_state")
    val nrNsaState: String? = null,  // CONNECTED, NOT_RESTRICTED, etc.
    
    @SerializedName("operator_name")
    val operatorName: String? = null,
    
    @SerializedName("operator_plmn")
    val operatorPlmn: String? = null
)

/**
 * Collection of LTE cells with PCell and SCells separated
 */
data class LteCellCollection(
    @SerializedName("pcell")
    val pcell: LteCellData?,
    
    @SerializedName("scells")
    val scells: List<LteCellData> = emptyList(),
    
    @SerializedName("neighbors_same_pci")
    val neighborsSamePci: List<LteCellData> = emptyList(),
    
    @SerializedName("neighbors")
    val neighbors: List<LteCellData> = emptyList(),
    
    @SerializedName("anchor_info")
    val anchorInfo: AnchorInfo? = null
)

/**
 * Anchor cell information (for NR NSA)
 */
data class AnchorInfo(
    @SerializedName("is_anchor")
    val isAnchor: Boolean = false,
    
    @SerializedName("anchor_earfcn")
    val anchorEarfcn: Int? = null,
    
    @SerializedName("anchor_pci")
    val anchorPci: Int? = null,
    
    @SerializedName("anchor_band")
    val anchorBand: Int? = null
)

/**
 * Complete LTE cell data
 */
data class LteCellData(
    // Identity
    @SerializedName("eci")
    val eci: Long?,           // E-UTRAN Cell Identifier (28-bit)
    
    @SerializedName("enb_id")
    val enbId: Int?,          // eNodeB ID (derived from ECI)
    
    @SerializedName("sector_id")
    val sectorId: Int?,       // Sector ID (derived from ECI)
    
    @SerializedName("pci")
    val pci: Int?,            // Physical Cell ID (0-503)
    
    @SerializedName("tac")
    val tac: Int?,            // Tracking Area Code
    
    // Frequency
    @SerializedName("earfcn")
    val earfcn: Int?,         // E-UTRA Absolute Radio Frequency Channel Number
    
    @SerializedName("band")
    val band: Int?,           // LTE Band number (1-71, etc.)
    
    @SerializedName("bandwidth")
    val bandwidth: Int?,      // Channel bandwidth in kHz
    
    // Signal measurements
    @SerializedName("rsrp")
    val rsrp: Int?,           // Reference Signal Received Power (-140 to -44 dBm)
    
    @SerializedName("rsrq")
    val rsrq: Int?,           // Reference Signal Received Quality (-20 to -3 dB)
    
    @SerializedName("rssi")
    val rssi: Int?,           // Received Signal Strength Indicator
    
    @SerializedName("sinr")
    val sinr: Int?,           // Signal to Interference plus Noise Ratio (dB)
    
    @SerializedName("cqi")
    val cqi: Int?,            // Channel Quality Indicator (0-15)
    
    @SerializedName("timing_advance")
    val timingAdvance: Int?,  // Timing Advance (0-1282)
    
    // Connection status
    @SerializedName("connection_status")
    val connectionStatus: String,  // "PRIMARY_SERVING", "SECONDARY_SERVING", "NONE"
    
    @SerializedName("is_registered")
    val isRegistered: Boolean = false,
    
    // Network
    @SerializedName("plmn")
    val plmn: String?,        // MCC+MNC
    
    @SerializedName("mcc")
    val mcc: String?,
    
    @SerializedName("mnc")
    val mnc: String?,
    
    // Quality flags
    @SerializedName("has_signal_data")
    val hasSignalData: Boolean = false
)

/**
 * Collection of NR cells
 */
data class NrCellCollection(
    @SerializedName("pcell")
    val pcell: NrCellData?,   // Primary NR cell (for SA) or main SCG cell
    
    @SerializedName("scells")
    val scells: List<NrCellData> = emptyList(),
    
    @SerializedName("neighbors_same_pci")
    val neighborsSamePci: List<NrCellData> = emptyList(),
    
    @SerializedName("neighbors")
    val neighbors: List<NrCellData> = emptyList()
)

/**
 * Complete NR/5G cell data
 */
data class NrCellData(
    // Identity
    @SerializedName("nci")
    val nci: Long?,           // NR Cell Identifier (36-bit)
    
    @SerializedName("gnb_id")
    val gnbId: Long?,         // gNodeB ID (derived from NCI)
    
    @SerializedName("sector_id")
    val sectorId: Int?,       // Sector ID (derived from NCI)
    
    @SerializedName("pci")
    val pci: Int?,            // Physical Cell ID (0-1007)
    
    @SerializedName("tac")
    val tac: Int?,            // 5G Tracking Area Code
    
    // Frequency
    @SerializedName("nrarfcn")
    val nrarfcn: Int?,        // NR Absolute Radio Frequency Channel Number
    
    @SerializedName("band")
    val band: Int?,           // NR Band (n1, n78, etc. stored as number)
    
    @SerializedName("bandwidth")
    val bandwidth: Int?,      // Channel bandwidth in kHz
    
    // SS (Synchronization Signal) measurements
    @SerializedName("ss_rsrp")
    val ssRsrp: Int?,         // SS Reference Signal Received Power
    
    @SerializedName("ss_rsrq")
    val ssRsrq: Int?,         // SS Reference Signal Received Quality
    
    @SerializedName("ss_sinr")
    val ssSinr: Int?,         // SS Signal to Interference plus Noise Ratio
    
    // CSI (Channel State Information) measurements
    @SerializedName("csi_rsrp")
    val csiRsrp: Int?,        // CSI Reference Signal Received Power
    
    @SerializedName("csi_rsrq")
    val csiRsrq: Int?,        // CSI Reference Signal Received Quality
    
    @SerializedName("csi_sinr")
    val csiSinr: Int?,        // CSI Signal to Interference plus Noise Ratio
    
    // Connection status
    @SerializedName("connection_status")
    val connectionStatus: String,  // "PRIMARY_SERVING", "SECONDARY_SERVING", "NONE"
    
    @SerializedName("is_registered")
    val isRegistered: Boolean = false,
    
    // Network
    @SerializedName("plmn")
    val plmn: String?,
    
    @SerializedName("mcc")
    val mcc: String?,
    
    @SerializedName("mnc")
    val mnc: String?,
    
    // Quality flags
    @SerializedName("has_signal_data")
    val hasSignalData: Boolean = false
)

/**
 * GSM cell data (for legacy support)
 */
data class GsmCellData(
    @SerializedName("cid")
    val cid: Int?,
    
    @SerializedName("lac")
    val lac: Int?,
    
    @SerializedName("arfcn")
    val arfcn: Int?,
    
    @SerializedName("bsic")
    val bsic: Int?,
    
    @SerializedName("rssi")
    val rssi: Int?,
    
    @SerializedName("ber")
    val ber: Int?,
    
    @SerializedName("timing_advance")
    val timingAdvance: Int?,
    
    @SerializedName("connection_status")
    val connectionStatus: String,
    
    @SerializedName("plmn")
    val plmn: String?
)

/**
 * WCDMA/UMTS cell data
 */
data class WcdmaCellData(
    @SerializedName("cid")
    val cid: Int?,
    
    @SerializedName("lac")
    val lac: Int?,
    
    @SerializedName("psc")
    val psc: Int?,           // Primary Scrambling Code
    
    @SerializedName("uarfcn")
    val uarfcn: Int?,
    
    @SerializedName("rscp")
    val rscp: Int?,          // Received Signal Code Power
    
    @SerializedName("ecno")
    val ecno: Int?,          // Ec/No (Ec/Io)
    
    @SerializedName("connection_status")
    val connectionStatus: String,
    
    @SerializedName("plmn")
    val plmn: String?
)
