package com.netlogger.alpha.network

import android.content.Context
import android.content.SharedPreferences
import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.netlogger.alpha.data.MeasurementData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

/**
 * API Service for uploading measurements to the backend server.
 *
 * Sends MeasurementData directly in its native format (snake_case),
 * matching the format used when saving to files.
 */
class ApiService(context: Context) {

    companion object {
        private const val PREFS_NAME = "netlogger_api_prefs"
        private const val KEY_SERVER_URL = "server_url"
        private const val KEY_API_KEY = "api_key"
        private const val DEFAULT_SERVER_URL = ""

        private const val CONNECT_TIMEOUT = 30000
        private const val READ_TIMEOUT = 30000
    }

    private val prefs: SharedPreferences = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    // Gson configured to match the MeasurementData format
    private val gson: Gson = GsonBuilder()
        .serializeNulls()
        .create()

    // ============================================================
    // Configuration
    // ============================================================

    /**
     * Get the configured server URL
     */
    fun getServerUrl(): String {
        return prefs.getString(KEY_SERVER_URL, DEFAULT_SERVER_URL) ?: DEFAULT_SERVER_URL
    }

    /**
     * Set the server URL
     */
    fun setServerUrl(url: String) {
        prefs.edit().putString(KEY_SERVER_URL, url.trimEnd('/')).apply()
    }

    /**
     * Get the configured API key
     */
    fun getApiKey(): String? {
        return prefs.getString(KEY_API_KEY, null)
    }

    /**
     * Set the API key
     */
    fun setApiKey(key: String?) {
        if (key.isNullOrBlank()) {
            prefs.edit().remove(KEY_API_KEY).apply()
        } else {
            prefs.edit().putString(KEY_API_KEY, key).apply()
        }
    }

    /**
     * Check if server is configured
     */
    fun isConfigured(): Boolean {
        val url = getServerUrl()
        return url.isNotBlank() && url != DEFAULT_SERVER_URL
    }

    // ============================================================
    // Upload Methods
    // ============================================================

    /**
     * Upload a single measurement to the server.
     * Sends MeasurementData directly in its native format.
     */
    suspend fun uploadMeasurement(measurement: MeasurementData): UploadResult {
        return withContext(Dispatchers.IO) {
            try {
                // Serialize MeasurementData directly - no conversion needed
                val jsonBody = gson.toJson(measurement)

                val url = URL("${getServerUrl()}/api/v1/measurements/")
                val connection = url.openConnection() as HttpURLConnection

                try {
                    connection.requestMethod = "POST"
                    connection.setRequestProperty("Content-Type", "application/json")
                    connection.setRequestProperty("Accept", "application/json")

                    // Add API key if configured
                    getApiKey()?.let { apiKey ->
                        connection.setRequestProperty("X-API-Key", apiKey)
                    }

                    connection.doOutput = true
                    connection.connectTimeout = CONNECT_TIMEOUT
                    connection.readTimeout = READ_TIMEOUT

                    // Write request body
                    OutputStreamWriter(connection.outputStream, "UTF-8").use { writer ->
                        writer.write(jsonBody)
                        writer.flush()
                    }

                    val responseCode = connection.responseCode
                    val responseBody = if (responseCode in 200..299) {
                        connection.inputStream.bufferedReader().use { it.readText() }
                    } else {
                        connection.errorStream?.bufferedReader()?.use { it.readText() } ?: "Unknown error"
                    }

                    if (responseCode in 200..299) {
                        val response = gson.fromJson(responseBody, ApiUploadResponse::class.java)
                        UploadResult.Success(
                            message = response.message ?: "Upload successful",
                            ids = response.ids ?: emptyList()
                        )
                    } else {
                        UploadResult.Error(
                            message = "Server error ($responseCode): $responseBody",
                            code = responseCode
                        )
                    }
                } finally {
                    connection.disconnect()
                }
            } catch (e: Exception) {
                UploadResult.Error(
                    message = "Upload failed: ${e.message}",
                    code = -1
                )
            }
        }
    }

    /**
     * Upload multiple measurements in a batch.
     */
    suspend fun uploadBatch(measurements: List<MeasurementData>): UploadResult {
        return withContext(Dispatchers.IO) {
            try {
                val batchRequest = BatchUploadRequest(
                    measurements = measurements
                )
                val jsonBody = gson.toJson(batchRequest)

                val url = URL("${getServerUrl()}/api/v1/measurements/batch")
                val connection = url.openConnection() as HttpURLConnection

                try {
                    connection.requestMethod = "POST"
                    connection.setRequestProperty("Content-Type", "application/json")
                    connection.setRequestProperty("Accept", "application/json")

                    getApiKey()?.let { apiKey ->
                        connection.setRequestProperty("X-API-Key", apiKey)
                    }

                    connection.doOutput = true
                    connection.connectTimeout = CONNECT_TIMEOUT
                    connection.readTimeout = READ_TIMEOUT

                    OutputStreamWriter(connection.outputStream, "UTF-8").use { writer ->
                        writer.write(jsonBody)
                        writer.flush()
                    }

                    val responseCode = connection.responseCode
                    val responseBody = if (responseCode in 200..299) {
                        connection.inputStream.bufferedReader().use { it.readText() }
                    } else {
                        connection.errorStream?.bufferedReader()?.use { it.readText() } ?: "Unknown error"
                    }

                    if (responseCode in 200..299) {
                        val response = gson.fromJson(responseBody, ApiUploadResponse::class.java)
                        UploadResult.Success(
                            message = response.message ?: "Batch upload successful",
                            ids = response.ids ?: emptyList()
                        )
                    } else {
                        UploadResult.Error(
                            message = "Server error ($responseCode): $responseBody",
                            code = responseCode
                        )
                    }
                } finally {
                    connection.disconnect()
                }
            } catch (e: Exception) {
                UploadResult.Error(
                    message = "Batch upload failed: ${e.message}",
                    code = -1
                )
            }
        }
    }

    /**
     * Test connection to the server
     */
    suspend fun testConnection(): UploadResult {
        return withContext(Dispatchers.IO) {
            try {
                val url = URL("${getServerUrl()}/api/v1/health")
                val connection = url.openConnection() as HttpURLConnection

                try {
                    connection.requestMethod = "GET"
                    connection.setRequestProperty("Accept", "application/json")
                    connection.connectTimeout = 10000
                    connection.readTimeout = 10000

                    val responseCode = connection.responseCode

                    if (responseCode in 200..299) {
                        UploadResult.Success(
                            message = "Connection successful",
                            ids = emptyList()
                        )
                    } else {
                        UploadResult.Error(
                            message = "Server returned $responseCode",
                            code = responseCode
                        )
                    }
                } finally {
                    connection.disconnect()
                }
            } catch (e: Exception) {
                UploadResult.Error(
                    message = "Connection failed: ${e.message}",
                    code = -1
                )
            }
        }
    }
}

// ============================================================
// Request/Response Data Classes
// ============================================================

/**
 * Batch upload request - wraps list of measurements
 */
data class BatchUploadRequest(
    val measurements: List<MeasurementData>
)

/**
 * Server response for upload operations
 */
data class ApiUploadResponse(
    val success: Boolean?,
    val message: String?,
    val count: Int?,
    val ids: List<Int>?
)

// ============================================================
// Result Types
// ============================================================

/**
 * Result of an upload operation
 */
sealed class UploadResult {
    data class Success(
        val message: String,
        val ids: List<Int>
    ) : UploadResult()

    data class Error(
        val message: String,
        val code: Int
    ) : UploadResult()
}