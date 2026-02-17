package com.netlogger.alpha.ui

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.netlogger.alpha.R
import com.netlogger.alpha.data.ContinuousLogger
import com.netlogger.alpha.data.LiveDisplayData
import com.netlogger.alpha.databinding.FragmentContinuousMeasurementBinding
import kotlinx.coroutines.launch
import java.io.File

/**
 * Fragment for continuous/route measurement mode.
 * Logs measurements every second while active, displaying live metrics.
 */
class ContinuousMeasurementFragment : Fragment() {

    private var _binding: FragmentContinuousMeasurementBinding? = null
    private val binding get() = _binding!!

    private lateinit var continuousLogger: ContinuousLogger

    // Callback to notify MainActivity of logging state changes
    var onLoggingStateChanged: ((Boolean) -> Unit)? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentContinuousMeasurementBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        continuousLogger = ContinuousLogger(requireContext())

        // Set up the callback for live display updates
        continuousLogger.onMeasurementCaptured = { liveData ->
            updateLiveDisplay(liveData)
        }

        setupUI()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        // Make sure to stop logging if fragment is destroyed while logging
        if (continuousLogger.isLogging()) {
            continuousLogger.cancelSession()
        }
        _binding = null
    }

    private fun setupUI() {
        // Initial state - show instructions
        showIdleState()
    }

    /**
     * Check if currently logging
     */
    fun isLogging(): Boolean = continuousLogger.isLogging()

    /**
     * Called by MainActivity when LOG button is pressed
     */
    fun toggleLogging() {
        if (continuousLogger.isLogging()) {
            stopLogging()
        } else {
            startLogging()
        }
    }

    private fun startLogging() {
        if (!continuousLogger.hasRequiredPermissions()) {
            showMessage("Permissions required")
            return
        }

        val started = continuousLogger.startSession(viewLifecycleOwner.lifecycleScope)

        if (started) {
            showLoggingState()
            onLoggingStateChanged?.invoke(true)
            showMessage("Logging started")
        } else {
            showMessage("Failed to start logging")
        }
    }

    private fun stopLogging() {
        binding.tvStatus.text = "Finalizing session..."

        viewLifecycleOwner.lifecycleScope.launch {
            val sessionFile = continuousLogger.stopSession()

            if (sessionFile != null) {
                showSessionComplete(sessionFile)
                showMessage("Session saved: ${sessionFile.name}")
            } else {
                showMessage("No measurements captured")
                showIdleState()
            }

            onLoggingStateChanged?.invoke(false)
        }
    }

    /**
     * Update the live display with current measurement data
     */
    private fun updateLiveDisplay(data: LiveDisplayData) {
        if (_binding == null) return

        // Update technology and operator
        binding.tvTechnology.text = data.technology
        binding.tvOperator.text = data.operator ?: "Unknown"

        // Update LTE metrics
        binding.tvLteRsrp.text = data.lteRsrp?.let { "$it" } ?: "--"
        binding.tvLteRsrq.text = data.lteRsrq?.let { "$it" } ?: "--"
        binding.tvLteSinr.text = data.lteSinr?.let { "$it" } ?: "--"

        // Color code LTE RSRP
        data.lteRsrp?.let { rsrp ->
            val color = when {
                rsrp >= -80 -> android.R.color.holo_green_light
                rsrp >= -95 -> android.R.color.holo_green_dark
                rsrp >= -105 -> android.R.color.holo_orange_light
                rsrp >= -115 -> android.R.color.holo_orange_dark
                else -> android.R.color.holo_red_light
            }
            binding.tvLteRsrp.setTextColor(ContextCompat.getColor(requireContext(), color))
        }

        // Update NR metrics (show/hide based on NSA status)
        if (data.isNrNsa && (data.nrSsRsrp != null || data.nrSsRsrq != null)) {
            binding.layoutNrMetrics.visibility = View.VISIBLE
            binding.tvNrSsRsrp.text = data.nrSsRsrp?.let { "$it" } ?: "--"
            binding.tvNrSsRsrq.text = data.nrSsRsrq?.let { "$it" } ?: "--"
            binding.tvNrSsSinr.text = data.nrSsSinr?.let { "$it" } ?: "--"

            // Color code NR SS-RSRP
            data.nrSsRsrp?.let { rsrp ->
                val color = when {
                    rsrp >= -80 -> android.R.color.holo_green_light
                    rsrp >= -95 -> android.R.color.holo_green_dark
                    rsrp >= -105 -> android.R.color.holo_orange_light
                    rsrp >= -115 -> android.R.color.holo_orange_dark
                    else -> android.R.color.holo_red_light
                }
                binding.tvNrSsRsrp.setTextColor(ContextCompat.getColor(requireContext(), color))
            }
        } else {
            binding.layoutNrMetrics.visibility = View.GONE
        }

        // Update session stats
        binding.tvPointCount.text = "${data.pointCount}"
        binding.tvElapsedTime.text = formatElapsedTime(data.elapsedSeconds)

        // Update GPS status
        if (data.hasLocation) {
            val accuracy = data.locationAccuracy?.toInt() ?: 0
            binding.tvGpsIndicator.text = "📍 ${accuracy}m"
            val gpsColor = when {
                accuracy <= 5 -> android.R.color.holo_green_light
                accuracy <= 10 -> android.R.color.holo_green_dark
                accuracy <= 20 -> android.R.color.holo_orange_light
                else -> android.R.color.holo_orange_dark
            }
            binding.tvGpsIndicator.setTextColor(ContextCompat.getColor(requireContext(), gpsColor))
        } else {
            binding.tvGpsIndicator.text = "📍 No GPS"
            binding.tvGpsIndicator.setTextColor(ContextCompat.getColor(requireContext(), android.R.color.holo_red_light))
        }

        // Update status
        binding.tvStatus.text = "Recording..."
    }

    private fun formatElapsedTime(seconds: Long): String {
        val hrs = seconds / 3600
        val mins = (seconds % 3600) / 60
        val secs = seconds % 60
        return if (hrs > 0) {
            String.format("%d:%02d:%02d", hrs, mins, secs)
        } else {
            String.format("%02d:%02d", mins, secs)
        }
    }

    private fun showIdleState() {
        binding.layoutLiveMetrics.visibility = View.GONE
        binding.layoutSessionStats.visibility = View.GONE
        binding.layoutSessionComplete.visibility = View.GONE
        binding.layoutInstructions.visibility = View.VISIBLE
        binding.tvStatus.text = "Ready to start logging"
    }

    private fun showLoggingState() {
        binding.layoutInstructions.visibility = View.GONE
        binding.layoutSessionComplete.visibility = View.GONE
        binding.layoutLiveMetrics.visibility = View.VISIBLE
        binding.layoutSessionStats.visibility = View.VISIBLE

        // Reset displays
        binding.tvLteRsrp.text = "--"
        binding.tvLteRsrq.text = "--"
        binding.tvLteSinr.text = "--"
        binding.tvNrSsRsrp.text = "--"
        binding.tvNrSsRsrq.text = "--"
        binding.tvNrSsSinr.text = "--"
        binding.tvPointCount.text = "0"
        binding.tvElapsedTime.text = "00:00"
        binding.tvStatus.text = "Starting..."
    }

    private fun showSessionComplete(sessionFile: File) {
        binding.layoutLiveMetrics.visibility = View.GONE
        binding.layoutSessionStats.visibility = View.GONE
        binding.layoutInstructions.visibility = View.GONE
        binding.layoutSessionComplete.visibility = View.VISIBLE

        binding.tvSessionFilename.text = sessionFile.name
        binding.tvSessionPath.text = sessionFile.parent ?: ""

        // Show file size
        val sizeKb = sessionFile.length() / 1024
        binding.tvSessionSize.text = "${sizeKb} KB"

        binding.tvStatus.text = "Session saved"

        // New session button
        binding.btnNewSession.setOnClickListener {
            showIdleState()
        }
    }

    private fun showMessage(message: String) {
        Toast.makeText(requireContext(), message, Toast.LENGTH_SHORT).show()
    }
}
