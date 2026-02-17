package com.netlogger.alpha.data

import android.content.Context
import android.location.Location
import com.google.gson.GsonBuilder
import com.netlogger.alpha.location.LocationProvider
import com.netlogger.alpha.network.CellInfoReader
import com.netlogger.alpha.network.CellReadResult
import java.io.File
import java.text.SimpleDateFormat
import java.util.*

/**
 * Central logger that combines cell info and location data
 * into complete measurement snapshots.
 */
class MeasurementLogger(context: Context) {

    private val cellInfoReader = CellInfoReader(context)
    private val locationProvider = LocationProvider(context)

    private val gson = GsonBuilder()
        .setPrettyPrinting()
        .serializeNulls()
        .create()

    private val gsonCompact = GsonBuilder()
        .serializeNulls()
        .create()

    // Storage directory for logs
    private val storageDir: File =
        File(context.getExternalFilesDir(null), "measurements").apply {
            if (!exists()) mkdirs()
        }

    /**
     * Start continuous GPS updates (call in onResume)
     */
    fun startGpsUpdates(onLocationUpdate: ((Location) -> Unit)? = null) {
        locationProvider.startContinuousUpdates(onLocationUpdate)
    }

    /**
     * Stop continuous GPS updates (call in onPause)
     */
    fun stopGpsUpdates() {
        locationProvider.stopContinuousUpdates()
    }

    /**
     * Get current GPS accuracy in meters
     */
    fun getCurrentGpsAccuracy(): Float? {
        return locationProvider.getCurrentAccuracy()
    }

    /**
     * Check if GPS has good accuracy
     */
    fun hasGoodGpsAccuracy(thresholdMeters: Float = 10f): Boolean {
        return locationProvider.hasGoodLocation(thresholdMeters)
    }

    /**
     * Capture a complete measurement snapshot
     */
    suspend fun captureMeasurement(): MeasurementResult {
        // Get location (uses cached if good, otherwise requests fresh)
        val location = try {
            locationProvider.getCurrentLocation()
        } catch (e: Exception) {
            null
        }

        // Get cell information
        val cellResult = cellInfoReader.getCellData()

        return when (cellResult) {
            is CellReadResult.Success -> {
                val measurement = MeasurementData(
                    deviceInfo = DeviceInfo(),
                    location = location,
                    networkType = cellResult.networkTypeInfo,
                    lteCells = cellResult.lteCells,
                    nrCells = cellResult.nrCells,
                    gsmCells = cellResult.gsmCells,
                    wcdmaCells = cellResult.wcdmaCells,
                    rawCellCount = cellResult.rawCellCount
                )
                MeasurementResult.Success(measurement)
            }
            is CellReadResult.Error -> {
                MeasurementResult.Error(cellResult.message)
            }
        }
    }

    /**
     * Convert measurement to pretty JSON
     */
    fun toJson(measurement: MeasurementData, pretty: Boolean = true): String {
        return if (pretty) {
            gson.toJson(measurement)
        } else {
            gsonCompact.toJson(measurement)
        }
    }

    /**
     * Save measurement to file
     */
    fun saveMeasurement(measurement: MeasurementData): File {
        val dateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val timeFormat = SimpleDateFormat("HHmmss", Locale.US)
        val date = Date(measurement.timestamp)

        val filename = "measurement_${dateFormat.format(date)}_${timeFormat.format(date)}.json"
        val file = File(storageDir, filename)

        file.writeText(toJson(measurement))
        return file
    }

    /**
     * Append measurement to daily log file (JSON Lines format)
     */
    fun appendToLog(measurement: MeasurementData): File {
        val dateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val date = Date(measurement.timestamp)

        val filename = "log_${dateFormat.format(date)}.jsonl"
        val file = File(storageDir, filename)

        val jsonLine = gsonCompact.toJson(measurement)
        file.appendText(jsonLine + "\n")

        return file
    }

    /**
     * Get all saved measurement files
     */
    fun getSavedFiles(): List<File> {
        return storageDir.listFiles()?.toList() ?: emptyList()
    }

    /**
     * Get storage directory path
     */
    fun getStorageDirectory(): String {
        return storageDir.absolutePath
    }

    /**
     * Check if we have all required permissions
     */
    fun hasRequiredPermissions(): Boolean {
        return cellInfoReader.hasPermissions() && locationProvider.hasPermission()
    }

    /**
     * Generate a summary string for display
     */
    fun generateSummary(measurement: MeasurementData): String {
        return buildString {
            appendLine("═══════════════════════════════════════")
            appendLine("📍 MEASUREMENT SUMMARY")
            appendLine("═══════════════════════════════════════")
            appendLine()

            // Network Type
            appendLine("📶 Network: ${measurement.networkType.displayName}")
            appendLine("   Operator: ${measurement.networkType.operatorName ?: "Unknown"}")
            appendLine("   PLMN: ${measurement.networkType.operatorPlmn ?: "N/A"}")
            appendLine()

            // Location
            measurement.location?.let { loc ->
                appendLine("🗺️ Location:")
                appendLine("   Lat: %.6f".format(loc.latitude))
                appendLine("   Lon: %.6f".format(loc.longitude))
                appendLine("   Accuracy: %.1f m".format(loc.accuracy))
                loc.altitude?.let { appendLine("   Altitude: %.1f m".format(it)) }
            } ?: appendLine("🗺️ Location: Not available")
            appendLine()

            // LTE PCell
            measurement.lteCells.pcell?.let { pcell ->
                appendLine("📱 LTE PCell (Primary Serving):")
                appendLine("   PCI: ${pcell.pci ?: "N/A"}")
                appendLine("   EARFCN: ${pcell.earfcn ?: "N/A"} (Band ${pcell.band ?: "N/A"})")
                appendLine("   ECI: ${pcell.eci ?: "N/A"}")
                appendLine("   eNB ID: ${pcell.enbId ?: "N/A"}")
                appendLine("   TAC: ${pcell.tac ?: "N/A"}")
                appendLine("   RSRP: ${pcell.rsrp?.let { "$it dBm" } ?: "N/A"}")
                appendLine("   RSRQ: ${pcell.rsrq?.let { "$it dB" } ?: "N/A"}")
                appendLine("   SINR: ${pcell.sinr?.let { "$it dB" } ?: "N/A"}")
                pcell.timingAdvance?.let { appendLine("   TA: $it") }
            }
            appendLine()

            // LTE SCells
            if (measurement.lteCells.scells.isNotEmpty()) {
                appendLine("📱 LTE SCells (Carrier Aggregation):")
                measurement.lteCells.scells.forEachIndexed { idx, scell ->
                    appendLine("   SCell ${idx + 1}:")
                    appendLine("      PCI: ${scell.pci ?: "N/A"}, Band ${scell.band ?: "N/A"}")
                    appendLine("      RSRP: ${scell.rsrp?.let { "$it dBm" } ?: "N/A"}")
                }
                appendLine()
            }

            // Anchor Info
            measurement.lteCells.anchorInfo?.let { anchor ->
                if (anchor.isAnchor) {
                    appendLine("⚓ LTE Anchor for NR NSA:")
                    appendLine("   Band: ${anchor.anchorBand}")
                    appendLine("   EARFCN: ${anchor.anchorEarfcn}")
                    appendLine("   PCI: ${anchor.anchorPci}")
                    appendLine()
                }
            }

            // NR Cells
            measurement.nrCells.pcell?.let { nr ->
                appendLine("📡 NR/5G Cell:")
                appendLine("   PCI: ${nr.pci ?: "N/A"}")
                appendLine("   NRARFCN: ${nr.nrarfcn ?: "N/A"} (Band n${nr.band ?: "N/A"})")
                appendLine("   NCI: ${nr.nci ?: "N/A"}")
                appendLine("   SS-RSRP: ${nr.ssRsrp?.let { "$it dBm" } ?: "N/A"}")
                appendLine("   SS-RSRQ: ${nr.ssRsrq?.let { "$it dB" } ?: "N/A"}")
                appendLine("   SS-SINR: ${nr.ssSinr?.let { "$it dB" } ?: "N/A"}")
                appendLine()
            }

            // NR SCells
            if (measurement.nrCells.scells.isNotEmpty()) {
                appendLine("📡 NR SCells:")
                measurement.nrCells.scells.forEachIndexed { idx, scell ->
                    appendLine("   NR SCell ${idx + 1}:")
                    appendLine("      PCI: ${scell.pci ?: "N/A"}, Band n${scell.band ?: "N/A"}")
                    appendLine("      SS-RSRP: ${scell.ssRsrp?.let { "$it dBm" } ?: "N/A"}")
                }
                appendLine()
            }

            // LTE Neighbors - Same PCI (potential interference/handover candidates)
            if (measurement.lteCells.neighborsSamePci.isNotEmpty()) {
                appendLine("⚠️ LTE Neighbors SAME PCI (${measurement.lteCells.neighborsSamePci.size}):")
                measurement.lteCells.neighborsSamePci.forEach { neighbor ->
                    val rsrpStr = neighbor.rsrp?.let { "$it dBm" } ?: "N/A"
                    appendLine("   PCI ${neighbor.pci ?: "?"} | Band ${neighbor.band ?: "?"} | EARFCN ${neighbor.earfcn ?: "?"} | RSRP: $rsrpStr")
                }
                appendLine()
            }

            // LTE Neighbors - Different PCI
            if (measurement.lteCells.neighbors.isNotEmpty()) {
                appendLine("📶 LTE Neighbors (${measurement.lteCells.neighbors.size}):")
                measurement.lteCells.neighbors.take(5).forEach { neighbor ->
                    val rsrpStr = neighbor.rsrp?.let { "$it dBm" } ?: "N/A"
                    appendLine("   PCI ${neighbor.pci ?: "?"} | Band ${neighbor.band ?: "?"} | RSRP: $rsrpStr")
                }
                if (measurement.lteCells.neighbors.size > 5) {
                    appendLine("   ... and ${measurement.lteCells.neighbors.size - 5} more")
                }
                appendLine()
            }

            // NR Neighbors - Same PCI
            if (measurement.nrCells.neighborsSamePci.isNotEmpty()) {
                appendLine("⚠️ NR Neighbors SAME PCI (${measurement.nrCells.neighborsSamePci.size}):")
                measurement.nrCells.neighborsSamePci.forEach { neighbor ->
                    val rsrpStr = neighbor.ssRsrp?.let { "$it dBm" } ?: "N/A"
                    appendLine("   PCI ${neighbor.pci ?: "?"} | Band n${neighbor.band ?: "?"} | NRARFCN ${neighbor.nrarfcn ?: "?"} | SS-RSRP: $rsrpStr")
                }
                appendLine()
            }

            // NR Neighbors - Different PCI
            if (measurement.nrCells.neighbors.isNotEmpty()) {
                appendLine("📡 NR Neighbors (${measurement.nrCells.neighbors.size}):")
                measurement.nrCells.neighbors.take(5).forEach { neighbor ->
                    val rsrpStr = neighbor.ssRsrp?.let { "$it dBm" } ?: "N/A"
                    appendLine("   PCI ${neighbor.pci ?: "?"} | Band n${neighbor.band ?: "?"} | SS-RSRP: $rsrpStr")
                }
                if (measurement.nrCells.neighbors.size > 5) {
                    appendLine("   ... and ${measurement.nrCells.neighbors.size - 5} more")
                }
                appendLine()
            }

            // Device Info
            appendLine("📱 Device:")
            appendLine("   ${measurement.deviceInfo.manufacturer} ${measurement.deviceInfo.model}")
            appendLine("   Android ${measurement.deviceInfo.androidVersion} (API ${measurement.deviceInfo.sdkVersion})")
            appendLine()

            appendLine("═══════════════════════════════════════")
            appendLine("Total cells detected: ${measurement.rawCellCount}")
            appendLine("Timestamp: ${measurement.timestampIso}")
        }
    }
}

/**
 * Result wrapper for measurement operations
 */
sealed class MeasurementResult {
    data class Success(val measurement: MeasurementData) : MeasurementResult()
    data class Error(val message: String) : MeasurementResult()
}