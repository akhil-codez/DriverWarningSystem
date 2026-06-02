package com.example.driverwarning

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.localbroadcastmanager.content.LocalBroadcastManager
import com.google.android.gms.location.*
import kotlinx.coroutines.*
import java.util.concurrent.ConcurrentLinkedQueue

/**
 * Background service for sensor collection and inference.
 */
class SensorService : Service(), SensorEventListener {
    
    private lateinit var sensorManager: SensorManager
    private lateinit var fusedLocationClient: FusedLocationProviderClient
    private lateinit var modelRunner: TFLiteModelRunner
    private lateinit var featureExtractor: FeatureExtractor
    private lateinit var alertManager: AlertManager
    private lateinit var dataLogger: DataLogger
    
    private val sensorBuffer = ConcurrentLinkedQueue<SensorSample>()
    private val curveDetector = CurveDetector()
    private val bufferDurationMs = 3000L // 3 seconds
    
    private var lastAccelData = FloatArray(3)
    private var lastGyroData = FloatArray(3)
    private var lastLocation: Location? = null
    
    private val serviceScope = CoroutineScope(Dispatchers.Default + SupervisorJob())
    
    companion object {
        private const val TAG = "SensorService"
        private const val NOTIFICATION_ID = 1001
        private const val CHANNEL_ID = "driver_warning_channel"
    }
    
    private var wakeLock: android.os.PowerManager.WakeLock? = null

    override fun onCreate() {
        super.onCreate()
        Log.d(TAG, "Service created")
        
        // Acquire WakeLock
        try {
            val powerManager = getSystemService(android.os.PowerManager::class.java)
            wakeLock = powerManager.newWakeLock(android.os.PowerManager.PARTIAL_WAKE_LOCK, "DriverWarning::SensorServiceWakeLock")
            wakeLock?.acquire(10 * 60 * 1000L /*10 minutes*/)
        } catch (e: Exception) {
            Log.e(TAG, "Error acquiring WakeLock", e)
        }
        
        sensorManager = getSystemService(SENSOR_SERVICE) as SensorManager
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this)
        modelRunner = TFLiteModelRunner(this)
        featureExtractor = FeatureExtractor()
        alertManager = AlertManager(this)
        dataLogger = DataLogger(this)
        
        // Start logging immediately when service starts
        dataLogger.startLogging()
        
        // Test model to verify it's working
        ModelTest.testModel(modelRunner, featureExtractor)
        
        createNotificationChannel()
        startForeground(NOTIFICATION_ID, createNotification())
        
        startSensorCollection()
        startInferenceLoop()
        startSensorSamplingTicker()
    }
    
    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Driver Warning Service",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Monitors driving behavior and provides alerts"
            }
            
            val notificationManager = getSystemService(NotificationManager::class.java)
            notificationManager.createNotificationChannel(channel)
        }
    }
    
    private fun createNotification(): Notification {
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Driver Warning Active")
            .setContentText("Monitoring driving behavior...")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }
    
    private fun startSensorCollection() {
        Log.d(TAG, "Starting sensor collection")
        
        // Register accelerometer
        sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let { accel ->
            sensorManager.registerListener(this, accel, SensorManager.SENSOR_DELAY_GAME)
            Log.d(TAG, "Accelerometer registered")
        } ?: Log.w(TAG, "Accelerometer not available")
        
        // Register gyroscope
        sensorManager.getDefaultSensor(Sensor.TYPE_GYROSCOPE)?.let { gyro ->
            sensorManager.registerListener(this, gyro, SensorManager.SENSOR_DELAY_GAME)
            Log.d(TAG, "Gyroscope registered")
        } ?: Log.w(TAG, "Gyroscope not available")
        
        // Start location updates
        val locationRequest = LocationRequest.Builder(100L) // 10 Hz
            .setPriority(Priority.PRIORITY_HIGH_ACCURACY)
            .build()
        
        try {
            fusedLocationClient.requestLocationUpdates(
                locationRequest,
                locationCallback,
                mainLooper
            )
            Log.d(TAG, "Location updates started")
        } catch (e: SecurityException) {
            Log.e(TAG, "Location permission not granted", e)
        }
    }
    
    private var lastStableLocation: Location? = null
    private var lastHeading: Float = 0f
    private var lastHeadingTime: Long = 0L

    private val locationCallback = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            result.lastLocation?.let { location ->
                lastLocation = location
                
                // Jitter Filter: If speed < 2.0 m/s (~7.2 km/h), force it to 0 to prevent stationary jitter
                if (location.speed >= 2.0f) {
                    lastStableLocation = location
                } else {
                    if (lastStableLocation != null && location.distanceTo(lastStableLocation!!) < 30f) {
                        val pinnedLocation = Location(location)
                        pinnedLocation.latitude = lastStableLocation!!.latitude
                        pinnedLocation.longitude = lastStableLocation!!.longitude
                        pinnedLocation.speed = 0f
                        pinnedLocation.bearing = lastStableLocation!!.bearing
                        lastLocation = pinnedLocation
                    } else {
                        // Keep location but force speed to 0 since we assume we are stopped or just starting
                        val stationaryLocation = Location(location)
                        stationaryLocation.speed = 0f
                        lastLocation = stationaryLocation
                        lastStableLocation = stationaryLocation
                    }
                }

                
                val broadcastLoc = lastLocation!!
                
                // Emulator Sensor Synthesizer
                val currentTime = System.currentTimeMillis()
                if (lastHeadingTime > 0L && location.speed > 2.0f && location.hasBearing()) {
                    val dt = (currentTime - lastHeadingTime) / 1000.0f
                    if (dt > 0.1f) {
                        var angleDiff = location.bearing - lastHeading
                        if (angleDiff > 180f) angleDiff -= 360f
                        if (angleDiff < -180f) angleDiff += 360f
                        
                        val omegaRad = Math.toRadians(angleDiff.toDouble()) / dt
                        val lateralAccel = location.speed * omegaRad
                        
                        // If physical sensors are completely flatline (emulator) inject dynamics!
                        if (Math.abs(lastAccelData[0]) < 0.1f && Math.abs(lastGyroData[2]) < 0.05f) {
                            lastGyroData[2] = omegaRad.toFloat()
                            lastAccelData[0] = lateralAccel.toFloat()
                        }
                    }
                }
                lastHeading = location.bearing
                lastHeadingTime = currentTime

                // Broadcast location update to MainActivity
                val intent = Intent(MainActivity.ACTION_LOCATION_UPDATE).apply {
                    putExtra("lat", broadcastLoc.latitude)
                    putExtra("lon", broadcastLoc.longitude)
                    putExtra("speed", broadcastLoc.speed)
                    putExtra("bearing", broadcastLoc.bearing)
                }
                LocalBroadcastManager.getInstance(this@SensorService).sendBroadcast(intent)
            }
        }
    }
    
    override fun onSensorChanged(event: SensorEvent) {
        when (event.sensor.type) {
            Sensor.TYPE_ACCELEROMETER -> {
                lastAccelData = event.values.clone()
            }
            Sensor.TYPE_GYROSCOPE -> {
                lastGyroData = event.values.clone()
            }
        }
    }
    
    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {
        // Not used
    }
    
    private fun addSensorSample() {
        if (lastLocation == null) {
            val route = RouteManager.getRoute()
            if (route != null && route.isNotEmpty()) {
                lastLocation = Location("mock").apply {
                    latitude = route[0].latitude
                    longitude = route[0].longitude
                    speed = 0f
                    bearing = 0f
                }
                Log.d("SensorService", "Mock location set to route start")
            }
        }
        val loc = lastLocation ?: return
        
        val sample = SensorSample(
            timestamp = System.currentTimeMillis(),
            lat = loc.latitude,
            lon = loc.longitude,
            speed = loc.speed,
            heading = loc.bearing,
            accX = lastAccelData[0],
            accY = lastAccelData[1],
            accZ = lastAccelData[2],
            gyroX = lastGyroData[0], // Keep in radians/sec to match training
            gyroY = lastGyroData[1],
            gyroZ = lastGyroData[2]
        )
        
        sensorBuffer.add(sample)
        
        // Remove old samples (keep only last 3 seconds)
        val cutoffTime = System.currentTimeMillis() - bufferDurationMs
        while (sensorBuffer.peek()?.timestamp ?: Long.MAX_VALUE < cutoffTime) {
            sensorBuffer.poll()
        }
        
        Log.v(TAG, "Buffer size: ${sensorBuffer.size}")
    }
    
    private fun startInferenceLoop() {
        Log.d(TAG, "Starting inference loop")
        
        serviceScope.launch {
            while (isActive) {
                delay(1000L) // Run inference every 1 second
                
                val window = sensorBuffer.toList()
                if (window.size >= 20) { // Increased from 5 to 20 (2s @ 10Hz) for stability
                    runInference(window)
                } else {
                    Log.v(TAG, "Insufficient samples: ${window.size}/5 (need location data)")
                }
            }
        }
    }
    
    private var firstPrediction = true
    
    private fun runInference(window: List<SensorSample>) {
        // Speed Gate: Don't alert if stationary or moving very slowly (< 2 m/s ~ 7 km/h)
        val currentSpeed = window.lastOrNull()?.speed ?: 0f
        val activeRoute = RouteManager.getRoute()
        
        // Speed Gate: Bypass if there's an active route, so users can preview curve warnings at rest!
        if (currentSpeed < 2.0f && (activeRoute == null || activeRoute.isEmpty())) {
            Log.v(TAG, "Speed too low for alerts: $currentSpeed m/s")
            return
        }

        try {
            // Extract features
            val features = featureExtractor.extractFeatures(window)
            Log.d(TAG, "Features: ${features.contentToString()}")
            
            // Normalize
            val normalizedFeatures = featureExtractor.normalize(features)
            Log.d(TAG, "Normalized: ${normalizedFeatures.contentToString()}")
            
            // Run model
            val probabilities = modelRunner.predict(normalizedFeatures)
            Log.d(TAG, "Probabilities: ${probabilities.contentToString()}")
            
            // Get predicted class
            val predictedClass = probabilities.indices.maxByOrNull { probabilities[it] } ?: 0
            val confidence = probabilities[predictedClass]
            
            val classNames = arrayOf("Safe", "Mild", "Urgent", "Hectic")
            
            // Curve Detection Fusion
            val route = RouteManager.getRoute()
            val curveStatus = curveDetector.detectCurveAhead(route, lastLocation)
            
            var fusedClass = predictedClass
            var fusedConfidence = confidence
            var displaySuffix = ""

            if (curveStatus.severity != CurveSeverity.SAFE && currentSpeed >= 2.0f) {
                Log.i(TAG, "Curve Detector: ${curveStatus.msg}")
                displaySuffix = " (Curve Ahead)"
                if (currentSpeed >= 3.0f) {
                    if (curveStatus.severity == CurveSeverity.URGENT && fusedClass < AlertManager.CLASS_URGENT) {
                        fusedClass = AlertManager.CLASS_URGENT
                        fusedConfidence = 0.9f
                    } else if (curveStatus.severity == CurveSeverity.MILD && fusedClass < AlertManager.CLASS_MILD) {
                        fusedClass = AlertManager.CLASS_MILD
                        fusedConfidence = 0.8f
                    }
                }
            }

            // Strictly override ML prediction if vehicle is practically stopped
            if (currentSpeed < 2.0f) {
                fusedClass = AlertManager.CLASS_SAFE
                fusedConfidence = 1.0f
            }

            val finalPredictionName = classNames[fusedClass] + displaySuffix
            Log.i(TAG, "Prediction: $finalPredictionName ($fusedConfidence)")
            
            // Show toast on first prediction
            if (firstPrediction) {
                firstPrediction = false
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    android.widget.Toast.makeText(
                        this@SensorService, 
                        "🎯 Predictions working! $finalPredictionName", 
                        android.widget.Toast.LENGTH_LONG
                    ).show()
                }
            }
            
            // Broadcast prediction update to MainActivity
            val intent = Intent(MainActivity.ACTION_PREDICTION_UPDATE).apply {
                putExtra("prediction", finalPredictionName)
                putExtra("confidence", fusedConfidence)
            }
            LocalBroadcastManager.getInstance(this@SensorService).sendBroadcast(intent)
            
            // Log for training data
            val lastSample = window.last()
            dataLogger.logSample(lastSample, finalPredictionName, fusedConfidence)
            
            // Trigger alert if needed
            alertManager.processPrediction(this@SensorService, fusedClass, fusedConfidence)
            
        } catch (e: Exception) {
            Log.e(TAG, "Inference error", e)
        }
    }
    
    override fun onDestroy() {
        super.onDestroy()
        Log.d(TAG, "Service destroyed")
        
        if (wakeLock?.isHeld == true) {
            wakeLock?.release()
        }
        
        sensorManager.unregisterListener(this)
        fusedLocationClient.removeLocationUpdates(locationCallback)
        alertManager.resetAlertState() // Reset alert state for next session
        
        dataLogger.stopLogging() // Save and close CSV file
        modelRunner.close()
        serviceScope.cancel()
    }
    
    private fun startSensorSamplingTicker() {
        Log.d("SensorService", "Starting sensor sampling ticker (10Hz)")
        serviceScope.launch {
            while (isActive) {
                delay(100L) // 10 Hz
                addSensorSample()
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null
}

