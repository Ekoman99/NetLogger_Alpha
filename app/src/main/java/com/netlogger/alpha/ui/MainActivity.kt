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
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.netlogger.alpha.R
import com.netlogger.alpha.data.MeasurementLogger
import com.netlogger.alpha.databinding.ActivityMainBinding
import com.netlogger.alpha.network.ApiService
import com.netlogger.alpha.network.UploadResult
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var measurementLogger: MeasurementLogger
    private lateinit var apiService: ApiService

    private var currentTab = Tab.SINGLE
    private var singleFragment: SingleMeasurementFragment? = null
    private var continuousFragment: ContinuousMeasurementFragment? = null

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
            startGpsTracking()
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

        // Show single measurement fragment by default
        if (savedInstanceState == null) {
            showSingleFragment()
        }
    }

    override fun onResume() {
        super.onResume()
        if (measurementLogger.hasRequiredPermissions()) {
            startGpsTracking()
        }
    }

    override fun onPause() {
        super.onPause()
        // Only stop GPS if not currently logging in continuous mode
        if (continuousFragment?.isLogging() != true) {
            measurementLogger.stopGpsUpdates()
            binding.tvGpsStatus.text = "📍 GPS: Paused"
            binding.tvGpsStatus.setTextColor(ContextCompat.getColor(this, android.R.color.darker_gray))
        }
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
            accuracy <= 5f -> "📍 ${accuracy.toInt()}m ✓✓" to android.R.color.holo_green_light
            accuracy <= 10f -> "📍 ${accuracy.toInt()}m ✓" to android.R.color.holo_green_dark
            accuracy <= 20f -> "📍 ${accuracy.toInt()}m" to android.R.color.holo_orange_light
            else -> "📍 ${accuracy.toInt()}m (wait)" to android.R.color.holo_orange_dark
        }

        binding.tvGpsStatus.text = statusText
        binding.tvGpsStatus.setTextColor(ContextCompat.getColor(this, statusColor))
    }

    private fun setupUI() {
        // Tab clicks
        binding.tabSingle.setOnClickListener {
            if (currentTab != Tab.SINGLE) {
                selectTab(Tab.SINGLE)
            }
        }

        binding.tabContinuous.setOnClickListener {
            if (currentTab != Tab.CONTINUOUS) {
                selectTab(Tab.CONTINUOUS)
            }
        }

        // Central LOG FAB
        binding.fabLog.setOnClickListener {
            if (measurementLogger.hasRequiredPermissions()) {
                handleLogButtonPress()
            } else {
                requestPermissions()
            }
        }

        // Settings button
        binding.btnSettings.setOnClickListener {
            showSettingsDialog()
        }

        // Initial state
        binding.tvGpsStatus.text = "📍 GPS: Waiting..."
        updateTabAppearance()
        updateFabAppearance()
    }

    private fun selectTab(tab: Tab) {
        // Don't allow tab switch while continuous logging is active
        if (continuousFragment?.isLogging() == true) {
            showMessage("Stop logging before switching tabs")
            return
        }

        currentTab = tab
        updateTabAppearance()
        updateFabAppearance()

        when (tab) {
            Tab.SINGLE -> showSingleFragment()
            Tab.CONTINUOUS -> showContinuousFragment()
        }
    }

    private fun updateTabAppearance() {
        val activeColor = ContextCompat.getColor(this, R.color.primary_blue)
        val inactiveColor = ContextCompat.getColor(this, android.R.color.darker_gray)

        when (currentTab) {
            Tab.SINGLE -> {
                binding.iconSingle.setColorFilter(activeColor)
                binding.labelSingle.setTextColor(activeColor)
                binding.iconContinuous.setColorFilter(inactiveColor)
                binding.labelContinuous.setTextColor(inactiveColor)
            }
            Tab.CONTINUOUS -> {
                binding.iconSingle.setColorFilter(inactiveColor)
                binding.labelSingle.setTextColor(inactiveColor)
                binding.iconContinuous.setColorFilter(activeColor)
                binding.labelContinuous.setTextColor(activeColor)
            }
        }
    }

    private fun updateFabAppearance() {
        val isLogging = continuousFragment?.isLogging() == true

        if (currentTab == Tab.CONTINUOUS && isLogging) {
            // Show STOP state
            binding.fabLog.setImageResource(android.R.drawable.ic_media_pause)
            binding.fabLog.backgroundTintList = ContextCompat.getColorStateList(this, android.R.color.holo_red_light)
        } else {
            // Show LOG/START state
            binding.fabLog.setImageResource(android.R.drawable.ic_input_add)
            binding.fabLog.backgroundTintList = ContextCompat.getColorStateList(this, R.color.primary_blue)
        }
    }

    private fun handleLogButtonPress() {
        when (currentTab) {
            Tab.SINGLE -> {
                singleFragment?.performMeasurement()
            }
            Tab.CONTINUOUS -> {
                continuousFragment?.toggleLogging()
            }
        }
    }

    private fun showSingleFragment() {
        val fragment = singleFragment ?: SingleMeasurementFragment().also {
            singleFragment = it
        }
        showFragment(fragment)
    }

    private fun showContinuousFragment() {
        val fragment = continuousFragment ?: ContinuousMeasurementFragment().also {
            continuousFragment = it
            it.onLoggingStateChanged = { isLogging ->
                updateFabAppearance()
            }
        }
        showFragment(fragment)
    }

    private fun showFragment(fragment: Fragment) {
        supportFragmentManager.beginTransaction()
            .replace(R.id.fragmentContainer, fragment)
            .commit()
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
            "⚠ Permissions required - tap LOG"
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
            val shortUrl = url.replace("https://", "").replace("http://", "").take(25)
            binding.tvServerStatus.text = "🟢 $shortUrl${if (url.length > 25) "..." else ""}"
            binding.tvServerStatus.setTextColor(ContextCompat.getColor(this, android.R.color.holo_green_dark))
        } else {
            binding.tvServerStatus.text = "⚪ Server not configured"
            binding.tvServerStatus.setTextColor(ContextCompat.getColor(this, android.R.color.holo_orange_dark))
        }
    }

    fun showSettingsDialog() {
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

    private fun showMessage(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    private enum class Tab {
        SINGLE, CONTINUOUS
    }
}