package com.netlogger.alpha.data

import android.content.Context
import com.google.gson.GsonBuilder
import com.netlogger.alpha.location.LocationProvider
import com.netlogger.alpha.network.CellInfoReader
import com.netlogger.alpha.network.CellReadResult
import kotlinx.coroutines.*
import java.io.File
import java.text.SimpleDateFormat
import java.time.Instant
import java.util.*

/**
 * Handles continuous measurement logging for drive testing.
 *
 * Writes measurements incrementally in JSONL format during logging,
 * then wraps everything into final session JSON when stopped.
 */
class ContinuousLogger(context: Context) {

    private val cellInfoReader = CellInfoReader(context)
    private val locationProvider = LocationProvider(context)

    private val gson = GsonBuilder()
        .setPrettyPrinting()
        .serializeNulls()
        .create()

    private val gsonCompact = GsonBuilder()
        .serializeNulls()
        .create()

    // Storage directories - use external storage so files are visible via USB
    private val sessionsDir: File = File(context.getExternalFilesDir(null), "sessions").apply {
        if (!exists()) mkdirs()
    }
    private val tempDir: File = File(context.getExternalFilesDir(null), "session_temp").apply {
        if (!exists()) mkdirs()
    }

    // Session state
    private var isLogging = false
    private var sessionId: String? = null
    private var sessionStartTime: Long = 0
    private var tempLogFile: File? = null
    private var measurementCount = 0
    private var loggingJob: Job? = null

    // Configurable interval (default 1 second)
    var intervalMs: Long = 1000L

    // Callback for live display updates
    var onMeasurementCaptured: ((LiveDisplayData) -> Unit)? = null

    /**
     * Check if currently logging
     */
    fun isLogging(): Boolean = isLogging

    /**
     * Get current session ID
     */
    fun getSessionId(): String? = sessionId

    /**
     * Get current measurement count
     */
    fun getMeasurementCount(): Int = measurementCount

    /**
     * Get elapsed time in seconds
     */
    fun getElapsedSeconds(): Long {
        return if (sessionStartTime > 0) {
            (System.currentTimeMillis() - sessionStartTime) / 1000
        } else 0
    }

    /**
     * Start continuous logging session
     */
    fun startSession(scope: CoroutineScope): Boolean {
        if (isLogging) return false
        if (!cellInfoReader.hasPermissions()) return false

        // Start GPS updates for this logger instance
        locationProvider.startContinuousUpdates(null)

        // Initialize session
        sessionId = UUID.randomUUID().toString()
        sessionStartTime = System.currentTimeMillis()
        measurementCount = 0

        // Create temp file for incremental writes
        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        tempLogFile = File(tempDir, "session_${timestamp}.jsonl")

        isLogging = true

        // Start the logging loop
        loggingJob = scope.launch(Dispatchers.IO) {
            while (isActive && isLogging) {
                try {
                    captureAndWriteMeasurement()
                } catch (e: Exception) {
                    // Log error but continue
                    e.printStackTrace()
                }
                delay(intervalMs)
            }
        }

        return true
    }

    /**
     * Stop logging and finalize session
     * Returns the final session file, or null if session was empty/failed
     */
    suspend fun stopSession(): File? {
        if (!isLogging) return null

        isLogging = false
        loggingJob?.cancel()
        loggingJob = null

        // Stop GPS updates
        locationProvider.stopContinuousUpdates()

        val endTime = System.currentTimeMillis()

        // If no measurements, clean up and return null
        if (measurementCount == 0) {
            cleanup()
            return null
        }

        return withContext(Dispatchers.IO) {
            try {
                finalizeSession(endTime)
            } catch (e: Exception) {
                e.printStackTrace()
                cleanup()
                null
            }
        }
    }

    /**
     * Cancel session without saving
     */
    fun cancelSession() {
        isLogging = false
        loggingJob?.cancel()
        loggingJob = null
        locationProvider.stopContinuousUpdates()
        cleanup()
    }

    /**
     * Capture a single measurement and write to temp file
     */
    private suspend fun captureAndWriteMeasurement() {
        // Get location (use cached from continuous updates)
        val location = locationProvider.getCachedLocation()

        // Get cell data
        val cellResult = cellInfoReader.getCellData()

        if (cellResult is CellReadResult.Success) {
            // Convert to session measurement format
            val measurement = createSessionMeasurement(location, cellResult)

            // Write to temp file (JSONL format)
            tempLogFile?.let { file ->
                val jsonLine = gsonCompact.toJson(measurement)
                file.appendText(jsonLine + "\n")
            }

            measurementCount++

            // Create live display data and notify callback
            val liveData = createLiveDisplayData(location, cellResult)
            withContext(Dispatchers.Main) {
                onMeasurementCaptured?.invoke(liveData)
            }
        }
    }

    /**
     * Create SessionMeasurement from captured data
     */
    private fun createSessionMeasurement(
        location: LocationData?,
        cellResult: CellReadResult.Success
    ): SessionMeasurement {
        val sessionLoc = location?.let {
            SessionLocation(
                latitude = it.latitude,
                longitude = it.longitude,
                accuracy = it.accuracy
            )
        }

        // Build primary cell info
        val primary = buildPrimaryCellInfo(cellResult)

        // Build secondary cells list
        val secondary = buildSecondaryCells(cellResult)

        // Build compact neighbor lists
        val lteNeighbors = buildCompactLteNeighbors(cellResult.lteCells.neighbors)
        val lteNeighborsSamePci = buildCompactLteNeighbors(cellResult.lteCells.neighborsSamePci)
        val nrNeighbors = buildCompactNrNeighbors(cellResult.nrCells.neighbors)

        return SessionMeasurement(
            timestamp = Instant.now().toString(),
            location = sessionLoc,
            primary = primary,
            secondary = secondary,
            lteNeighbors = lteNeighbors,
            lteNeighborsSamePci = lteNeighborsSamePci,
            nrNeighbors = nrNeighbors
        )
    }

    /**
     * Build primary cell info from cell result
     */
    private fun buildPrimaryCellInfo(cellResult: CellReadResult.Success): PrimaryCellInfo? {
        val ltePcell = cellResult.lteCells.pcell
        val nrPcell = cellResult.nrCells.pcell

        // For NR SA, use NR as primary
        if (cellResult.networkTypeInfo.isNrSa && nrPcell != null) {
            return PrimaryCellInfo(
                technology = "NR",
                registered = nrPcell.isRegistered,
                mcc = nrPcell.mcc,
                mnc = nrPcell.mnc,
                operator = cellResult.networkTypeInfo.operatorName,
                pci = nrPcell.pci,
                band = nrPcell.band,
                nci = nrPcell.nci,
                nrarfcn = nrPcell.nrarfcn,
                ssRsrp = nrPcell.ssRsrp,
                ssRsrq = nrPcell.ssRsrq,
                ssSinr = nrPcell.ssSinr
            )
        }

        // Otherwise LTE is primary (including NSA where LTE is anchor)
        if (ltePcell != null) {
            return PrimaryCellInfo(
                technology = "LTE",
                registered = ltePcell.isRegistered,
                mcc = ltePcell.mcc,
                mnc = ltePcell.mnc,
                operator = cellResult.networkTypeInfo.operatorName,
                eci = ltePcell.eci,
                pci = ltePcell.pci,
                tac = ltePcell.tac,
                earfcn = ltePcell.earfcn,
                band = ltePcell.band,
                bandwidth = ltePcell.bandwidth,
                rsrp = ltePcell.rsrp,
                rsrq = ltePcell.rsrq,
                sinr = ltePcell.sinr,
                timingAdvance = ltePcell.timingAdvance
            )
        }

        return null
    }

    /**
     * Build list of secondary cells (LTE SCells and NR in NSA mode)
     */
    private fun buildSecondaryCells(cellResult: CellReadResult.Success): List<SecondaryCellInfo> {
        val secondaryCells = mutableListOf<SecondaryCellInfo>()

        // Add LTE SCells
        cellResult.lteCells.scells.forEach { scell ->
            secondaryCells.add(
                SecondaryCellInfo(
                    technology = "LTE",
                    pci = scell.pci,
                    band = scell.band,
                    earfcn = scell.earfcn,
                    rsrp = scell.rsrp,
                    rsrq = scell.rsrq,
                    sinr = scell.sinr
                )
            )
        }

        // For NSA, add NR cells as secondary (including pcell since LTE is primary in NSA)
        if (cellResult.networkTypeInfo.isNrNsa) {
            cellResult.nrCells.pcell?.let { nr ->
                secondaryCells.add(
                    SecondaryCellInfo(
                        technology = "NR",
                        pci = nr.pci,
                        band = nr.band,
                        nrarfcn = nr.nrarfcn,
                        ssRsrp = nr.ssRsrp,
                        ssRsrq = nr.ssRsrq,
                        ssSinr = nr.ssSinr
                    )
                )
            }

            // Add NR SCells if any
            cellResult.nrCells.scells.forEach { scell ->
                secondaryCells.add(
                    SecondaryCellInfo(
                        technology = "NR",
                        pci = scell.pci,
                        band = scell.band,
                        nrarfcn = scell.nrarfcn,
                        ssRsrp = scell.ssRsrp,
                        ssRsrq = scell.ssRsrq,
                        ssSinr = scell.ssSinr
                    )
                )
            }
        }

        return secondaryCells
    }

    /**
     * Build compact LTE neighbor list from full cell data
     */
    private fun buildCompactLteNeighbors(neighbors: List<LteCellData>): List<CompactLteNeighbor> {
        return neighbors.map { cell ->
            CompactLteNeighbor(
                pci = cell.pci,
                earfcn = cell.earfcn,
                band = cell.band,
                rsrp = cell.rsrp,
                rsrq = cell.rsrq,
                rssi = cell.rssi
            )
        }
    }

    /**
     * Build compact NR neighbor list from full cell data
     */
    private fun buildCompactNrNeighbors(neighbors: List<NrCellData>): List<CompactNrNeighbor> {
        return neighbors.map { cell ->
            CompactNrNeighbor(
                pci = cell.pci,
                nrarfcn = cell.nrarfcn,
                band = cell.band,
                ssRsrp = cell.ssRsrp,
                ssRsrq = cell.ssRsrq,
                ssSinr = cell.ssSinr
            )
        }
    }

    /**
     * Create live display data for UI updates
     */
    private fun createLiveDisplayData(
        location: LocationData?,
        cellResult: CellReadResult.Success
    ): LiveDisplayData {
        val ltePcell = cellResult.lteCells.pcell
        val nrCell = if (cellResult.networkTypeInfo.isNrNsa) {
            cellResult.nrCells.pcell ?: cellResult.nrCells.scells.firstOrNull()
        } else if (cellResult.networkTypeInfo.isNrSa) {
            cellResult.nrCells.pcell
        } else null

        return LiveDisplayData(
            technology = cellResult.networkTypeInfo.displayName,
            operator = cellResult.networkTypeInfo.operatorName,
            isNrNsa = cellResult.networkTypeInfo.isNrNsa,
            lteRsrp = ltePcell?.rsrp,
            lteRsrq = ltePcell?.rsrq,
            lteSinr = ltePcell?.sinr,
            ltePci = ltePcell?.pci,
            lteBand = ltePcell?.band,
            nrSsRsrp = nrCell?.ssRsrp,
            nrSsRsrq = nrCell?.ssRsrq,
            nrSsSinr = nrCell?.ssSinr,
            nrPci = nrCell?.pci,
            nrBand = nrCell?.band,
            pointCount = measurementCount,
            elapsedSeconds = getElapsedSeconds(),
            hasLocation = location != null,
            locationAccuracy = location?.accuracy
        )
    }

    /**
     * Finalize session: read JSONL, compute summary, write final JSON
     */
    private fun finalizeSession(endTime: Long): File? {
        val logFile = tempLogFile ?: return null

        // Read all measurements from JSONL
        val measurements = mutableListOf<SessionMeasurement>()
        logFile.forEachLine { line ->
            if (line.isNotBlank()) {
                try {
                    val measurement = gsonCompact.fromJson(line, SessionMeasurement::class.java)
                    measurements.add(measurement)
                } catch (e: Exception) {
                    // Skip malformed lines
                }
            }
        }

        if (measurements.isEmpty()) {
            cleanup()
            return null
        }

        // Compute summary
        val summary = computeSummary(measurements, endTime)

        // Create session info
        val sessionInfo = SessionInfo(
            id = sessionId ?: UUID.randomUUID().toString(),
            startedAt = Instant.ofEpochMilli(sessionStartTime).toString(),
            endedAt = Instant.ofEpochMilli(endTime).toString(),
            intervalMs = intervalMs,
            pointCount = measurements.size,
            device = DeviceInfo()
        )

        // Create final session data
        val sessionData = SessionData(
            session = sessionInfo,
            summary = summary,
            measurements = measurements
        )

        // Write final JSON file
        val dateFormat = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US)
        val filename = "session_${dateFormat.format(Date(sessionStartTime))}_${sessionId?.take(8)}.json"
        val outputFile = File(sessionsDir, filename)
        outputFile.writeText(gson.toJson(sessionData))

        // Cleanup temp file
        cleanup()

        return outputFile
    }

    /**
     * Compute summary statistics from measurements
     */
    private fun computeSummary(measurements: List<SessionMeasurement>, endTime: Long): SessionSummary {
        val measurementsWithLocation = measurements.count { it.location != null }

        // Collect unique operators and technologies
        val operators = measurements.mapNotNull { it.primary?.operator }.distinct()
        val technologies = measurements.mapNotNull { it.primary?.technology }.distinct()

        // LTE RSRP stats
        val lteRsrpValues = measurements.mapNotNull { it.primary?.rsrp }
        val lteRsrpMin = lteRsrpValues.minOrNull()
        val lteRsrpMax = lteRsrpValues.maxOrNull()
        val lteRsrpAvg = if (lteRsrpValues.isNotEmpty()) lteRsrpValues.average().toInt() else null

        // NR SS-RSRP stats (from secondary cells in NSA or primary in SA)
        val nrRsrpValues = measurements.flatMap { m ->
            val fromSecondary = m.secondary.filter { it.technology == "NR" }.mapNotNull { it.ssRsrp }
            val fromPrimary = if (m.primary?.technology == "NR") listOfNotNull(m.primary.ssRsrp) else emptyList()
            fromSecondary + fromPrimary
        }
        val nrSsRsrpMin = nrRsrpValues.minOrNull()
        val nrSsRsrpMax = nrRsrpValues.maxOrNull()
        val nrSsRsrpAvg = if (nrRsrpValues.isNotEmpty()) nrRsrpValues.average().toInt() else null

        // Bounding box
        val locationsWithData = measurements.mapNotNull { it.location }
        val boundingBox = if (locationsWithData.isNotEmpty()) {
            BoundingBox(
                minLat = locationsWithData.minOf { it.latitude },
                maxLat = locationsWithData.maxOf { it.latitude },
                minLon = locationsWithData.minOf { it.longitude },
                maxLon = locationsWithData.maxOf { it.longitude }
            )
        } else null

        return SessionSummary(
            durationSeconds = (endTime - sessionStartTime) / 1000,
            measurementsWithLocation = measurementsWithLocation,
            operators = operators,
            technologies = technologies,
            lteRsrpMin = lteRsrpMin,
            lteRsrpMax = lteRsrpMax,
            lteRsrpAvg = lteRsrpAvg,
            nrSsRsrpMin = nrSsRsrpMin,
            nrSsRsrpMax = nrSsRsrpMax,
            nrSsRsrpAvg = nrSsRsrpAvg,
            boundingBox = boundingBox
        )
    }

    /**
     * Clean up temp files and reset state
     */
    private fun cleanup() {
        tempLogFile?.delete()
        tempLogFile = null
        sessionId = null
        sessionStartTime = 0
        measurementCount = 0
    }

    /**
     * Get sessions directory path
     */
    fun getSessionsDirectory(): String = sessionsDir.absolutePath

    /**
     * Get all saved session files
     */
    fun getSavedSessions(): List<File> {
        return sessionsDir.listFiles()?.filter { it.extension == "json" }?.sortedDescending() ?: emptyList()
    }

    /**
     * Check if we have required permissions
     */
    fun hasRequiredPermissions(): Boolean {
        return cellInfoReader.hasPermissions() && locationProvider.hasPermission()
    }

    /**
     * Start GPS tracking (delegate to location provider)
     */
    fun startGpsUpdates(onLocationUpdate: ((android.location.Location) -> Unit)? = null) {
        locationProvider.startContinuousUpdates(onLocationUpdate)
    }

    /**
     * Stop GPS tracking
     */
    fun stopGpsUpdates() {
        locationProvider.stopContinuousUpdates()
    }
}
