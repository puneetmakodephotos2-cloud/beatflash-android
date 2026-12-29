
package com.example.beatflash

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.camera2.CameraManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.Button
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.view.Gravity
import android.view.ViewGroup
import android.graphics.Color
import android.util.TypedValue
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.sqrt
import kotlin.math.max

class MainActivity : Activity() {

    private lateinit var cameraManager: CameraManager
    private var cameraId: String? = null

    private var audioRecord: AudioRecord? = null
    private var listeningThread: Thread? = null

    private val isListening = AtomicBoolean(false)
    private val handler = Handler(Looper.getMainLooper())

    private var sensitivity = 65
    private var isTorchOn = false

    private lateinit var statusText: TextView
    private lateinit var sensitivityText: TextView
    private lateinit var startButton: Button
    private lateinit var stopButton: Button

    private val permissions = arrayOf(
        Manifest.permission.RECORD_AUDIO,
        Manifest.permission.CAMERA
    )

    private val requestCode = 100

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        cameraManager =
            getSystemService(Context.CAMERA_SERVICE) as CameraManager

        findFlashCamera()
        createUI()
    }

    private fun findFlashCamera() {
        try {
            for (id in cameraManager.cameraIdList) {
                val characteristics =
                    cameraManager.getCameraCharacteristics(id)

                val hasFlash = characteristics.get(
                    android.hardware.camera2.CameraCharacteristics.FLASH_INFO_AVAILABLE
                ) ?: false

                if (hasFlash) {
                    cameraId = id
                    break
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun createUI() {

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(40, 40, 40, 40)
            setBackgroundColor(Color.rgb(18, 18, 18))
        }

        val title = TextView(this).apply {
            text = "BEAT FLASH"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 32f)
            gravity = Gravity.CENTER
        }

        statusText = TextView(this).apply {
            text = "Ready to start"
            setTextColor(Color.LTGRAY)
            setTextSize(18f)
            gravity = Gravity.CENTER
        }

        sensitivityText = TextView(this).apply {
            text = "Sensitivity: $sensitivity"
            setTextColor(Color.WHITE)
            setTextSize(16f)
            gravity = Gravity.CENTER
        }

        val seekBar = SeekBar(this).apply {
            max = 100
            progress = sensitivity

            setOnSeekBarChangeListener(
                object : SeekBar.OnSeekBarChangeListener {

                    override fun onProgressChanged(
                        seekBar: SeekBar?,
                        progress: Int,
                        fromUser: Boolean
                    ) {
                        sensitivity = progress
                        sensitivityText.text =
                            "Sensitivity: $sensitivity"
                    }

                    override fun onStartTrackingTouch(
                        seekBar: SeekBar?
                    ) {}

                    override fun onStopTrackingTouch(
                        seekBar: SeekBar?
                    ) {}
                }
            )
        }

        startButton = Button(this).apply {
            text = "START FLASH"
            setOnClickListener {
                checkPermissionsAndStart()
            }
        }

        stopButton = Button(this).apply {
            text = "STOP FLASH"
            isEnabled = false
            setOnClickListener {
                stopListening()
            }
        }

        layout.addView(title, matchParent())
        layout.addView(statusText, matchParent())
        layout.addView(sensitivityText, matchParent())
        layout.addView(seekBar, matchParent())
        layout.addView(startButton, matchParent())
        layout.addView(stopButton, matchParent())

        setContentView(layout)
    }

    private fun matchParent(): LinearLayout.LayoutParams {
        return LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply {
            setMargins(0, 25, 0, 25)
        }
    }

    private fun checkPermissionsAndStart() {

        val missingPermissions = permissions.filter {
            checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED
        }

        if (missingPermissions.isNotEmpty()) {
            requestPermissions(
                missingPermissions.toTypedArray(),
                requestCode
            )
        } else {
            startListening()
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(
            requestCode,
            permissions,
            grantResults
        )

        if (requestCode == this.requestCode) {

            if (grantResults.isNotEmpty() &&
                grantResults.all {
                    it == PackageManager.PERMISSION_GRANTED
                }
            ) {
                startListening()
            } else {
                statusText.text = "Microphone and camera permissions required"
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun startListening() {

        if (isListening.get()) return

        if (cameraId == null) {
            statusText.text = "No camera flash found"
            return
        }

        val sampleRate = 44100

        val minBuffer = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )

        if (minBuffer <= 0) {
            statusText.text = "Audio initialization failed"
            return
        }

        val bufferSize = max(minBuffer, 4096)

        try {
            audioRecord = AudioRecord(
                MediaRecorder.AudioSource.MIC,
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                bufferSize
            )

            if (audioRecord?.state != AudioRecord.STATE_INITIALIZED) {
                statusText.text = "Microphone unavailable"
                audioRecord?.release()
                audioRecord = null
                return
            }

            audioRecord?.startRecording()

            isListening.set(true)

            startButton.isEnabled = false
            stopButton.isEnabled = true
            statusText.text = "Listening for beats..."

            listeningThread = Thread {
                detectBeats(bufferSize)
            }

            listeningThread?.start()

        } catch (e: Exception) {
            isListening.set(false)
            statusText.text = "Could not start microphone"
            e.printStackTrace()
        }
    }

    private fun detectBeats(bufferSize: Int) {

        val buffer = ShortArray(bufferSize / 2)

        var noiseFloor = 0.015
        var lastFlashTime = 0L
        var previousLevel = 0.0

        while (isListening.get()) {

            val count = try {
                audioRecord?.read(
                    buffer,
                    0,
                    buffer.size
                ) ?: -1
            } catch (e: Exception) {
                -1
            }

            if (count <= 0) continue

            var sum = 0.0

            for (i in 0 until count) {
                val value = buffer[i].toDouble() / 32768.0
                sum += value * value
            }

            val rms = sqrt(sum / count)

            val now = System.currentTimeMillis()

            val threshold = max(
                0.025 + (100 - sensitivity) * 0.0015,
                noiseFloor * 2.2
            )

            val isPeak = rms > threshold &&
                    rms > previousLevel * 1.15

            if (isPeak && now - lastFlashTime > 180) {

                lastFlashTime = now

                handler.post {
                    pulseFlash()
                }

            } else {
                noiseFloor =
                    noiseFloor * 0.95 + rms * 0.05
            }

            previousLevel = rms
        }
    }

    private fun pulseFlash() {

        if (!isListening.get()) return

        val id = cameraId ?: return

        try {

            cameraManager.setTorchMode(id, true)
            isTorchOn = true

            handler.postDelayed({

                try {
                    cameraManager.setTorchMode(id, false)
                    isTorchOn = false
                } catch (e: Exception) {
                    e.printStackTrace()
                }

            }, 70)

        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun stopListening() {

        isListening.set(false)

        try {
            audioRecord?.stop()
        } catch (e: Exception) {
            e.printStackTrace()
        }

        try {
            audioRecord?.release()
        } catch (e: Exception) {
            e.printStackTrace()
        }

        audioRecord = null
        listeningThread = null

        handler.removeCallbacksAndMessages(null)

        if (isTorchOn) {
            try {
                cameraId?.let {
                    cameraManager.setTorchMode(it, false)
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
            isTorchOn = false
        }

        statusText.text = "Stopped"
        startButton.isEnabled = true
        stopButton.isEnabled = false
    }

    override fun onPause() {
        super.onPause()
        stopListening()
    }

    override fun onDestroy() {
        stopListening()
        super.onDestroy()
    }
}
