package com.netlogger.alpha.network

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import cz.mroczis.netmonster.core.INetMonster
import cz.mroczis.netmonster.core.factory.NetMonsterFactory
import cz.mroczis.netmonster.core.db.model.NetworkType
import cz.mroczis.netmonster.core.model.cell.*
import cz.mroczis.netmonster.core.model.connection.IConnection
import cz.mroczis.netmonster.core.model.connection.PrimaryConnection
import cz.mroczis.netmonster.core.model.connection.SecondaryConnection
import com.netlogger.alpha.data.*

/**
 * Cell information reader using NetMonster Core library.
 * Provides validated, accurate cell data across different device manufacturers.
 */
class CellInfoReader(private val context: Context) {
    
    private val netMonster: INetMonster by lazy {
        NetMonsterFactory.get(context)
    }
    
    private val telephonyManager: TelephonyManager by lazy {
        context.getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager
    }
    
    /**
     * Check if we have required permissions
     */
    fun hasPermissions(): Boolean {
        return ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == 
            PackageManager.PERMISSION_GRANTED &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE) == 
            PackageManager.PERMISSION_GRANTED
    }
    
    /**
     * Get all cell information using NetMonster Core
     */
    fun getCellData(): CellReadResult {
        if (!hasPermissions()) {
            return CellReadResult.Error("Missing required permissions")
        }
        
        return try {
            // Get all cells from NetMonster (merged from multiple sources)
            val allCells = netMonster.getCells()
            
            // Get network type information
            val subscriptionId = getDefaultSubscriptionId()
            val networkType = netMonster.getNetworkType(subscriptionId)
            
            // Separate cells by type
            val lteCells = allCells.filterIsInstance<CellLte>()
            val nrCells = allCells.filterIsInstance<CellNr>()
            val gsmCells = allCells.filterIsInstance<CellGsm>()
            val wcdmaCells = allCells.filterIsInstance<CellWcdma>()
            
            // Build LTE collection
            val lteCollection = buildLteCellCollection(lteCells, networkType)
            
            // Build NR collection
            val nrCollection = buildNrCellCollection(nrCells)
            
            // Build network type info
            val networkTypeInfo = buildNetworkTypeInfo(networkType, nrCells.isNotEmpty(), lteCollection)
            
            // Convert GSM and WCDMA cells
            val gsmData = gsmCells.map { it.toGsmCellData() }
            val wcdmaData = wcdmaCells.map { it.toWcdmaCellData() }
            
            CellReadResult.Success(
                networkTypeInfo = networkTypeInfo,
                lteCells = lteCollection,
                nrCells = nrCollection,
                gsmCells = gsmData,
                wcdmaCells = wcdmaData,
                rawCellCount = allCells.size
            )
        } catch (e: SecurityException) {
            CellReadResult.Error("Permission denied: ${e.message}")
        } catch (e: Exception) {
            CellReadResult.Error("Failed to read cell info: ${e.message}")
        }
    }
    
    /**
     * Build LTE cell collection with PCell, SCells, and neighbors separated
     * Neighbors are split into same-PCI (as serving cell) and different-PCI groups
     */
    private fun buildLteCellCollection(
        lteCells: List<CellLte>,
        networkType: NetworkType?
    ): LteCellCollection {
        val pcellRaw = lteCells.find { it.connectionStatus is PrimaryConnection }
        val pcell = pcellRaw?.toLteCellData()
        val servingPci = pcellRaw?.pci
        
        val scells = lteCells
            .filter { it.connectionStatus is SecondaryConnection }
            .map { it.toLteCellData() }
        
        // Get all neighbor cells (not primary or secondary serving)
        val allNeighbors = lteCells
            .filter { it.connectionStatus !is PrimaryConnection && it.connectionStatus !is SecondaryConnection }
        
        // Separate neighbors by PCI match with serving cell
        val neighborsSamePci = if (servingPci != null) {
            allNeighbors
                .filter { it.pci == servingPci }
                .map { it.toLteCellData() }
        } else emptyList()
        
        val neighborsDifferentPci = if (servingPci != null) {
            allNeighbors
                .filter { it.pci != servingPci }
                .map { it.toLteCellData() }
        } else {
            allNeighbors.map { it.toLteCellData() }
        }
        
        // Determine if PCell is anchor for NR NSA
        val anchorInfo = if (pcell != null && networkType?.toString()?.contains("Nsa", ignoreCase = true) == true) {
            AnchorInfo(
                isAnchor = true,
                anchorEarfcn = pcell.earfcn,
                anchorPci = pcell.pci,
                anchorBand = pcell.band
            )
        } else null
        
        return LteCellCollection(
            pcell = pcell,
            scells = scells,
            neighborsSamePci = neighborsSamePci,
            neighbors = neighborsDifferentPci,
            anchorInfo = anchorInfo
        )
    }
    
    /**
     * Build NR cell collection
     * Neighbors are split into same-PCI (as serving cell) and different-PCI groups
     */
    private fun buildNrCellCollection(nrCells: List<CellNr>): NrCellCollection {
        val pcellRaw = nrCells.find { it.connectionStatus is PrimaryConnection }
        val pcell = pcellRaw?.toNrCellData()
        val servingPci = pcellRaw?.pci
        
        // For NR NSA, check for secondary serving cells too (the NR cell might be secondary)
        val scellRaw = nrCells.find { it.connectionStatus is SecondaryConnection }
        val effectiveServingPci = servingPci ?: scellRaw?.pci
        
        val scells = nrCells
            .filter { it.connectionStatus is SecondaryConnection }
            .map { it.toNrCellData() }
        
        // Get all neighbor cells
        val allNeighbors = nrCells
            .filter { it.connectionStatus !is PrimaryConnection && it.connectionStatus !is SecondaryConnection }
        
        // Separate neighbors by PCI match with serving/secondary cell
        val neighborsSamePci = if (effectiveServingPci != null) {
            allNeighbors
                .filter { it.pci == effectiveServingPci }
                .map { it.toNrCellData() }
        } else emptyList()
        
        val neighborsDifferentPci = if (effectiveServingPci != null) {
            allNeighbors
                .filter { it.pci != effectiveServingPci }
                .map { it.toNrCellData() }
        } else {
            allNeighbors.map { it.toNrCellData() }
        }
        
        return NrCellCollection(
            pcell = pcell,
            scells = scells,
            neighborsSamePci = neighborsSamePci,
            neighbors = neighborsDifferentPci
        )
    }
    
    /**
     * Build network type information
     */
    private fun buildNetworkTypeInfo(
        networkType: NetworkType?,
        hasNrCells: Boolean,
        lteCollection: LteCellCollection
    ): NetworkTypeInfo {
        val typeString = networkType?.toString() ?: "UNKNOWN"
        
        val isNrNsa = typeString.contains("Nsa", ignoreCase = true)
        val isNrSa = typeString.contains("Nr", ignoreCase = true) && 
                     !typeString.contains("Nsa", ignoreCase = true) &&
                     typeString != "UNKNOWN"
        val isLteCa = lteCollection.scells.isNotEmpty() || 
                      typeString.contains("Ca", ignoreCase = true) ||
                      typeString.contains("Carrier", ignoreCase = true)
        
        val displayName = when {
            isNrSa -> "NR SA (5G Standalone)"
            isNrNsa -> "NR NSA (5G Non-Standalone)"
            isLteCa -> "LTE-A (Carrier Aggregation)"
            typeString.contains("Lte", ignoreCase = true) -> "LTE"
            typeString.contains("Wcdma", ignoreCase = true) -> "WCDMA/3G"
            typeString.contains("Gsm", ignoreCase = true) -> "GSM/2G"
            else -> typeString
        }
        
        // Extract NR NSA state if available
        val nrNsaState = if (isNrNsa) {
            extractNrNsaState(typeString)
        } else null
        
        return NetworkTypeInfo(
            displayName = displayName,
            technology = typeString,
            isNrAvailable = hasNrCells,
            isLteCa = isLteCa,
            isNrNsa = isNrNsa,
            isNrSa = isNrSa,
            nrNsaState = nrNsaState,
            operatorName = telephonyManager.networkOperatorName,
            operatorPlmn = telephonyManager.networkOperator
        )
    }
    
    /**
     * Extract NR NSA state from network type string
     */
    private fun extractNrNsaState(typeString: String): String {
        return when {
            typeString.contains("CONNECTED", ignoreCase = true) -> "CONNECTED"
            typeString.contains("NOT_RESTRICTED", ignoreCase = true) -> "NOT_RESTRICTED"
            typeString.contains("RESTRICTED", ignoreCase = true) -> "RESTRICTED"
            else -> "UNKNOWN"
        }
    }
    
    /**
     * Convert NetMonster CellLte to our LteCellData
     */
    private fun CellLte.toLteCellData(): LteCellData {
        val hasSignal = signal.rsrp != null || signal.rsrq != null
        
        // Extract eNB ID and sector from ECI (eci is Int in NetMonster)
        val eciLong = eci?.toLong()
        val enbId = eci?.let { it shr 8 }
        val sectorId = eci?.let { it and 0xFF }
        
        return LteCellData(
            eci = eciLong,
            enbId = enbId,
            sectorId = sectorId,
            pci = pci,
            tac = tac,
            earfcn = band?.channelNumber,
            band = band?.number,
            bandwidth = bandwidth,
            rsrp = signal.rsrp?.toInt(),
            rsrq = signal.rsrq?.toInt(),
            rssi = signal.rssi,
            sinr = signal.snr?.toInt(),
            cqi = signal.cqi,
            timingAdvance = signal.timingAdvance,
            connectionStatus = getConnectionStatusString(connectionStatus),
            isRegistered = connectionStatus is PrimaryConnection,
            plmn = network?.let { "${it.mcc}${it.mnc}" },
            mcc = network?.mcc,
            mnc = network?.mnc,
            hasSignalData = hasSignal
        )
    }
    
    /**
     * Convert NetMonster CellNr to our NrCellData
     */
    private fun CellNr.toNrCellData(): NrCellData {
        val hasSignal = signal.ssRsrp != null || signal.ssRsrq != null || 
                        signal.csiRsrp != null
        
        // Extract gNB ID and sector from NCI
        val gnbId = nci?.let { it shr 12 }
        val sectorId = nci?.let { (it and 0xFFF).toInt() }
        
        return NrCellData(
            nci = nci,
            gnbId = gnbId,
            sectorId = sectorId,
            pci = pci,
            tac = tac,
            nrarfcn = band?.channelNumber,
            band = band?.number,
            bandwidth = null, // Not always available
            ssRsrp = signal.ssRsrp?.toInt(),
            ssRsrq = signal.ssRsrq?.toInt(),
            ssSinr = signal.ssSinr?.toInt(),
            csiRsrp = signal.csiRsrp?.toInt(),
            csiRsrq = signal.csiRsrq?.toInt(),
            csiSinr = signal.csiSinr?.toInt(),
            connectionStatus = getConnectionStatusString(connectionStatus),
            isRegistered = connectionStatus is PrimaryConnection,
            plmn = network?.let { "${it.mcc}${it.mnc}" },
            mcc = network?.mcc,
            mnc = network?.mnc,
            hasSignalData = hasSignal
        )
    }
    
    /**
     * Convert NetMonster CellGsm to our GsmCellData
     */
    private fun CellGsm.toGsmCellData(): GsmCellData {
        return GsmCellData(
            cid = cid,
            lac = lac,
            arfcn = band?.channelNumber,
            bsic = bsic,
            rssi = signal.rssi,
            ber = signal.bitErrorRate,
            timingAdvance = signal.timingAdvance,
            connectionStatus = getConnectionStatusString(connectionStatus),
            plmn = network?.let { "${it.mcc}${it.mnc}" }
        )
    }
    
    /**
     * Convert NetMonster CellWcdma to our WcdmaCellData
     */
    private fun CellWcdma.toWcdmaCellData(): WcdmaCellData {
        return WcdmaCellData(
            cid = ci,
            lac = lac,
            psc = psc,
            uarfcn = band?.channelNumber,
            rscp = signal.rscp,
            ecno = signal.ecno?.toInt(),
            connectionStatus = getConnectionStatusString(connectionStatus),
            plmn = network?.let { "${it.mcc}${it.mnc}" }
        )
    }
    
    /**
     * Convert NetMonster connection status to string
     */
    private fun getConnectionStatusString(status: IConnection?): String {
        return when (status) {
            is PrimaryConnection -> "PRIMARY_SERVING"
            is SecondaryConnection -> "SECONDARY_SERVING"
            else -> "NONE"
        }
    }
    
    /**
     * Get default data subscription ID
     */
    private fun getDefaultSubscriptionId(): Int {
        return try {
            SubscriptionManager.getDefaultDataSubscriptionId()
        } catch (e: Exception) {
            SubscriptionManager.DEFAULT_SUBSCRIPTION_ID
        }
    }
}

/**
 * Result wrapper for cell reading operations
 */
sealed class CellReadResult {
    data class Success(
        val networkTypeInfo: NetworkTypeInfo,
        val lteCells: LteCellCollection,
        val nrCells: NrCellCollection,
        val gsmCells: List<GsmCellData>,
        val wcdmaCells: List<WcdmaCellData>,
        val rawCellCount: Int
    ) : CellReadResult()
    
    data class Error(val message: String) : CellReadResult()
}
