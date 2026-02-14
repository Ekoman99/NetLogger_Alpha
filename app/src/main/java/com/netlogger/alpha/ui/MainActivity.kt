package com.netlogger.alpha.ui

import android.Manifest
import android.content.pm.PackageManager
import android.location.Location
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.netlogger.alpha.R
import com.netlogger.alpha.data.MeasurementData
import com.netlogger.alpha.data.MeasurementLogger
import com.netlogger.alpha.data.MeasurementResult
import com.netlogger.alpha.databinding.ActivityMainBinding
import com.netlogger.alpha.network.ApiService
import com.netlogger.alpha.network.UploadResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var measurementLogger: MeasurementLogger
    private lateinit var apiService: ApiService

    private var lastMeasurement: MeasurementData? = null
    private var displayMode = DisplayMode.SUMMARY

    private val requiredPermissions = arrayOf(
        Manifest.permission.ACCESS_FINE_LOCATION,
        Manifest.permission.ACCESS_COARSE_LOCATION,
        Manifest.permission.READ_PHONE_STATE
    )

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val allGranted = permissions.all { it.value }
        if (allGranted) {
            updatePermissionStatus()
            startGpsTracking() // Start GPS after permissions granted
            showMessage("Permissions granted! Ready to log.")
        } else {
            showMessage("Some permissions denied. App may not work correctly.")
            updatePermissionStatus()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        measurementLogger = MeasurementLogger(this)
        apiService = ApiService(this)

        setupUI()
        checkPermissions()
        updateServerStatus()
    }

    override fun onResume() {
        super.onResume()
        // Start GPS tracking when app is visible
        if (measurementLogger.hasRequiredPermissions()) {
            startGpsTracking()
        }
    }

    override fun onPause() {
        super.onPause()
        // Stop GPS tracking when app goes to background
        measurementLogger.stopGpsUpdates()
        binding.tvGpsStatus.text = "📍 GPS: Paused"
        binding.tvGpsStatus.setTextColor(ContextCompat.getColor(this, android.R.color.darker_gray))
    }

    private fun startGpsTracking() {
        binding.tvGpsStatus.text = "📍 GPS: Starting..."
        binding.tvGpsStatus.setTextColor(ContextCompat.getColor(this, android.R.color.holo_orange_light))

        measurementLogger.startGpsUpdates { location ->
            updateGpsStatus(location)
        }
    }

    private fun updateGpsStatus(location: Location) {
        val accuracy = location.accuracy
        val (statusText, statusColor) = when {
            accuracy <= 5f -> "📍 GPS: ${accuracy.toInt()}m ✓✓" to android.R.color.holo_green_light
            accuracy <= 10f -> "📍 GPS: ${accuracy.toInt()}m ✓" to android.R.color.holo_green_dark
            accuracy <= 20f -> "📍 GPS: ${accuracy.toInt()}m" to android.R.color.holo_orange_light
            else -> "📍 GPS: ${accuracy.toInt()}m (waiting...)" to android.R.color.holo_orange_dark
        }

        binding.tvGpsStatus.text = statusText
        binding.tvGpsStatus.setTextColor(ContextCompat.getColor(this, statusColor))
    }

    private fun setupUI() {
        // Log button click
        binding.btnLog.setOnClickListener {
            if (measurementLogger.hasRequiredPermissions()) {
                performMeasurement()
            } else {
                requestPermissions()
            }
        }

        // Toggle display mode button
        binding.btnToggleView.setOnClickListener {
            toggleDisplayMode()
        }

        // Upload button
        binding.btnUpload.setOnClickListener {
            lastMeasurement?.let { measurement ->
                if (apiService.isConfigured()) {
                    uploadMeasurement(measurement)
                } else {
                    showMessage("Configure server in Settings first")
                    showSettingsDialog()
                }
            } ?: showMessage("No measurement to upload")
        }

        // Save button
        binding.btnSave.setOnClickListener {
            lastMeasurement?.let { measurement ->
                saveMeasurement(measurement)
            } ?: showMessage("No measurement to save")
        }

        // Settings button
        binding.btnSettings.setOnClickListener {
            showSettingsDialog()
        }

        // Initial state
        binding.btnToggleView.isEnabled = false
        binding.btnUpload.isEnabled = false
        binding.btnSave.isEnabled = false
        binding.tvGpsStatus.text = "📍 GPS: Waiting for permissions..."
        updateDisplayModeButton()
    }

    private fun checkPermissions() {
        val missingPermissions = requiredPermissions.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }

        if (missingPermissions.isNotEmpty()) {
            requestPermissions()
        }

        updatePermissionStatus()
    }

    private fun requestPermissions() {
        permissionLauncher.launch(requiredPermissions)
    }

    private fun updatePermissionStatus() {
        val hasPerms = measurementLogger.hasRequiredPermissions()
        binding.tvPermissionStatus.text = if (hasPerms) {
            "✓ Permissions granted"
        } else {
            "⚠ Permissions required - tap LOG to grant"
        }
        binding.tvPermissionStatus.setTextColor(
            ContextCompat.getColor(
                this,
                if (hasPerms) android.R.color.holo_green_dark else android.R.color.holo_orange_dark
            )
        )
    }

    private fun updateServerStatus() {
        if (apiService.isConfigured()) {
            val url = apiService.getServerUrl()
            val shortUrl = url.replace("https://", "").replace("http://", "").take(30)
            binding.tvServerStatus.text = "🟢 Server: $shortUrl${if (url.length > 30) "..." else ""}"
            binding.tvServerStatus.setTextColor(ContextCompat.getColor(this, android.R.color.holo_green_dark))
        } else {
            binding.tvServerStatus.text = "⚪ Server not configured"
            binding.tvServerStatus.setTextColor(ContextCompat.getColor(this, android.R.color.holo_orange_dark))
        }
    }

    private fun showSettingsDialog() {
        val dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_settings, null)
        val editServerUrl = dialogView.findViewById<EditText>(R.id.editServerUrl)
        val editApiKey = dialogView.findViewById<EditText>(R.id.editApiKey)
        val btnTestConnection = dialogView.findViewById<Button>(R.id.btnTestConnection)
        val txtConnectionStatus = dialogView.findViewById<TextView>(R.id.txtConnectionStatus)

        // Load current values
        editServerUrl.setText(apiService.getServerUrl())
        editApiKey.setText(apiService.getApiKey() ?: "")

        val dialog = AlertDialog.Builder(this, R.style.Theme_NetLoggerAlpha_Dialog)
            .setTitle("⚙️ Server Settings")
            .setView(dialogView)
            .setPositiveButton("Save") { _, _ ->
                val serverUrl = editServerUrl.text.toString().trim()
                val apiKey = editApiKey.text.toString().trim()

                if (serverUrl.isNotBlank()) {
                    apiService.setServerUrl(serverUrl)
                    apiService.setApiKey(apiKey.ifBlank { null })
                    updateServerStatus()
                    showMessage("Settings saved")
                } else {
                    showMessage("Server URL cannot be empty")
                }
            }
            .setNegativeButton("Cancel", null)
            .create()

        // Test connection button
        btnTestConnection.setOnClickListener {
            val serverUrl = editServerUrl.text.toString().trim()
            if (serverUrl.isBlank()) {
                txtConnectionStatus.text = "Enter a server URL first"
                txtConnectionStatus.setTextColor(ContextCompat.getColor(this, android.R.color.holo_red_light))
                return@setOnClickListener
            }

            // Temporarily save URL for testing
            apiService.setServerUrl(serverUrl)
            apiService.setApiKey(editApiKey.text.toString().trim().ifBlank { null })

            txtConnectionStatus.text = "Testing connection..."
            txtConnectionStatus.setTextColor(ContextCompat.getColor(this, android.R.color.white))
            btnTestConnection.isEnabled = false

            lifecycleScope.launch {
                val result = apiService.testConnection()

                when (result) {
                    is UploadResult.Success -> {
                        txtConnectionStatus.text = "✓ Connection successful!"
                        txtConnectionStatus.setTextColor(ContextCompat.getColor(this@MainActivity, android.R.color.holo_green_light))
                    }
                    is UploadResult.Error -> {
                        txtConnectionStatus.text = "✗ ${result.message}"
                        txtConnectionStatus.setTextColor(ContextCompat.getColor(this@MainActivity, android.R.color.holo_red_light))
                    }
                }
                btnTestConnection.isEnabled = true
            }
        }

        dialog.show()
    }

    private fun performMeasurement() {
        binding.btnLog.isEnabled = false
        binding.progressBar.visibility = View.VISIBLE
        binding.tvStatus.text = "Capturing measurement..."

        lifecycleScope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    measurementLogger.captureMeasurement()
                }

                when (result) {
                    is MeasurementResult.Success -> {
                        lastMeasurement = result.measurement
                        displayMeasurement(result.measurement)
                        binding.btnToggleView.isEnabled = true
                        binding.btnUpload.isEnabled = true
                        binding.btnSave.isEnabled = true
                        val accuracy = result.measurement.location?.accuracy?.toInt() ?: -1
                        binding.tvStatus.text = "Captured! GPS accuracy: ${accuracy}m"
                    }
                    is MeasurementResult.Error -> {
                        binding.tvOutput.text = "Error: ${result.message}"
                        binding.tvStatus.text = "Measurement failed"
                    }
                }
            } catch (e: Exception) {
                binding.tvOutput.text = "Exception: ${e.message}"
                binding.tvStatus.text = "Measurement failed"
            } finally {
                binding.btnLog.isEnabled = true
                binding.progressBar.visibility = View.GONE
            }
        }
    }

    private fun displayMeasurement(measurement: MeasurementData) {
        binding.tvOutput.text = when (displayMode) {
            DisplayMode.SUMMARY -> measurementLogger.generateSummary(measurement)
            DisplayMode.JSON -> measurementLogger.toJson(measurement, pretty = true)
        }

        // Scroll to top
        binding.scrollView.post {
            binding.scrollView.fullScroll(View.FOCUS_UP)
        }
    }

    private fun toggleDisplayMode() {
        displayMode = when (displayMode) {
            DisplayMode.SUMMARY -> DisplayMode.JSON
            DisplayMode.JSON -> DisplayMode.SUMMARY
        }
        updateDisplayModeButton()
        lastMeasurement?.let { displayMeasurement(it) }
    }

    private fun updateDisplayModeButton() {
        binding.btnToggleView.text = when (displayMode) {
            DisplayMode.SUMMARY -> "Show JSON"
            DisplayMode.JSON -> "Show Summary"
        }
    }

    private fun uploadMeasurement(measurement: MeasurementData) {
        binding.btnUpload.isEnabled = false
        binding.progressBar.visibility = View.VISIBLE
        binding.tvStatus.text = "Uploading to server..."

        lifecycleScope.launch {
            try {
                val result = apiService.uploadMeasurement(measurement)

                when (result) {
                    is UploadResult.Success -> {
                        binding.tvStatus.text = "✓ Uploaded successfully (ID: ${result.ids.firstOrNull() ?: "N/A"})"
                        showMessage("Upload successful!")
                    }
                    is UploadResult.Error -> {
                        binding.tvStatus.text = "✗ Upload failed: ${result.message}"
                        showMessage("Upload failed: ${result.message}")
                    }
                }
            } catch (e: Exception) {
                binding.tvStatus.text = "✗ Upload exception: ${e.message}"
                showMessage("Upload failed: ${e.message}")
            } finally {
                binding.btnUpload.isEnabled = true
                binding.progressBar.visibility = View.GONE
            }
        }
    }

    private fun saveMeasurement(measurement: MeasurementData) {
        lifecycleScope.launch {
            try {
                val file = withContext(Dispatchers.IO) {
                    measurementLogger.saveMeasurement(measurement)
                }
                showMessage("Saved: ${file.name}")

                // Also append to daily log
                withContext(Dispatchers.IO) {
                    measurementLogger.appendToLog(measurement)
                }
            } catch (e: Exception) {
                showMessage("Save failed: ${e.message}")
            }
        }
    }

    private fun showMessage(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    private enum class DisplayMode {
        SUMMARY, JSON
    }
}