package com.netlogger.alpha.ui

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.netlogger.alpha.data.MeasurementData
import com.netlogger.alpha.data.MeasurementLogger
import com.netlogger.alpha.data.MeasurementResult
import com.netlogger.alpha.databinding.FragmentSingleMeasurementBinding
import com.netlogger.alpha.network.ApiService
import com.netlogger.alpha.network.UploadResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Fragment for single/one-shot measurement mode.
 * Captures a single network measurement when the LOG button is pressed.
 */
class SingleMeasurementFragment : Fragment() {

    private var _binding: FragmentSingleMeasurementBinding? = null
    private val binding get() = _binding!!

    private lateinit var measurementLogger: MeasurementLogger
    private lateinit var apiService: ApiService

    private var lastMeasurement: MeasurementData? = null
    private var displayMode = DisplayMode.SUMMARY

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentSingleMeasurementBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        measurementLogger = MeasurementLogger(requireContext())
        apiService = ApiService(requireContext())

        setupUI()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    private fun setupUI() {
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
                    // Could trigger settings dialog via activity
                    (activity as? MainActivity)?.showSettingsDialog()
                }
            } ?: showMessage("No measurement to upload")
        }

        // Save button
        binding.btnSave.setOnClickListener {
            lastMeasurement?.let { measurement ->
                saveMeasurement(measurement)
            } ?: showMessage("No measurement to save")
        }

        // Initial state
        binding.btnToggleView.isEnabled = false
        binding.btnUpload.isEnabled = false
        binding.btnSave.isEnabled = false
        updateDisplayModeButton()
    }

    /**
     * Called by MainActivity when LOG button is pressed
     */
    fun performMeasurement() {
        if (!measurementLogger.hasRequiredPermissions()) {
            showMessage("Permissions required")
            return
        }

        binding.progressBar.visibility = View.VISIBLE
        binding.tvStatus.text = "Capturing measurement..."

        viewLifecycleOwner.lifecycleScope.launch {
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
                        binding.tvStatus.text = "✓ Captured! GPS accuracy: ${accuracy}m"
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

        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val result = apiService.uploadMeasurement(measurement)

                when (result) {
                    is UploadResult.Success -> {
                        binding.tvStatus.text = "✓ Uploaded (ID: ${result.ids.firstOrNull() ?: "N/A"})"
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
        viewLifecycleOwner.lifecycleScope.launch {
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
        Toast.makeText(requireContext(), message, Toast.LENGTH_SHORT).show()
    }

    private enum class DisplayMode {
        SUMMARY, JSON
    }
}
