package com.driverledger.track

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.driverledger.MainActivity
import com.driverledger.core.track.Fix

/**
 * Reads the device's own GPS while a drive is being recorded.
 *
 * A foreground service with a notification, because that is the only thing
 * Android actually allows. An app that is merely open does not keep receiving
 * location once something else — Google Maps, for instance — comes to the
 * front: the updates are throttled and then stopped. So the choice is a
 * visible, ongoing notice or a feature that quietly stops working the moment
 * it is needed.
 *
 * It uses the platform's own [LocationManager] rather than Google Play
 * Services' fused provider. The fused provider would give slightly better
 * positions for less battery, and it would add a Google dependency to an app
 * that has none and that promises its records cannot leave the phone. The
 * platform provider is enough to measure a distance.
 *
 * Nothing is stored here. Fixes go to [DriveRecorder], which turns them into a
 * distance with the tested arithmetic in :core, and only what the driver
 * confirms is ever written to the database.
 */
class DriveRecordingService : Service() {

    private var locationManager: LocationManager? = null

    private val listener = LocationListener { location -> handle(location) }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopRecording()
                return START_NOT_STICKY
            }

            ACTION_START -> {
                if (!startRecording()) {
                    stopRecording()
                    return START_NOT_STICKY
                }
            }
        }
        // Deliberately not sticky. If the system kills this service the drive
        // has been interrupted, and resurrecting it later would resume a
        // measurement with a hole in the middle and no way to say so.
        return START_NOT_STICKY
    }

    private fun startRecording(): Boolean {
        val granted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_FINE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) return false

        createChannel()
        // On Android 14 and later a foreground service must declare its type
        // when it starts, and the system throws if the manifest does not carry
        // the matching one. ServiceCompat handles the older signatures.
        try {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                buildNotification(null),
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
                } else {
                    0
                },
            )
        } catch (refused: RuntimeException) {
            // Starting a foreground service can be refused outright. Better to
            // report nothing recorded than to read GPS with no notice shown.
            return false
        }

        val manager = getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            ?: return false
        locationManager = manager

        return try {
            manager.requestLocationUpdates(
                LocationManager.GPS_PROVIDER,
                MIN_INTERVAL_MILLIS,
                MIN_DISTANCE_METRES,
                listener,
            )
            true
        } catch (missing: SecurityException) {
            false
        } catch (noProvider: IllegalArgumentException) {
            // No GPS on this device at all. The manifest marks the feature as
            // not required so the app still installs; this is where that ends
            // up, and typing the mileage still works.
            false
        }
    }

    private fun handle(location: Location) {
        DriveRecorder.onFix(
            Fix(
                atMillis = location.time,
                latitude = location.latitude,
                longitude = location.longitude,
                accuracyMetres = if (location.hasAccuracy()) {
                    location.accuracy.toDouble()
                } else {
                    null
                },
            )
        )
        notifyProgress()
    }

    private fun notifyProgress() {
        val state = DriveRecorder.state.value ?: return
        val manager = getSystemService(NotificationManager::class.java) ?: return
        manager.notify(NOTIFICATION_ID, buildNotification(state))
    }

    private fun stopRecording() {
        try {
            locationManager?.removeUpdates(listener)
        } catch (ignored: SecurityException) {
            // Permission revoked while recording; there is nothing to remove.
        }
        locationManager = null
        DriveRecorder.onServiceStopped()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        try {
            locationManager?.removeUpdates(listener)
        } catch (ignored: SecurityException) {
            // As above.
        }
        locationManager = null
        DriveRecorder.onServiceStopped()
        super.onDestroy()
    }

    private fun createChannel() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Recording a drive",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Shown only while you are recording a drive's mileage."
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    private fun buildNotification(state: RecordingState?): Notification {
        val open = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val miles = state?.miles
        val text = if (miles == null) {
            "Waiting for a GPS signal"
        } else {
            miles.toBigDecimal().setScale(1, java.math.RoundingMode.DOWN)
                .toPlainString() + " miles so far"
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Recording a drive")
            .setContentText(text)
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setContentIntent(open)
            .build()
    }

    companion object {
        const val ACTION_START = "com.driverledger.track.START"
        const val ACTION_STOP = "com.driverledger.track.STOP"

        private const val CHANNEL_ID = "drive-recording"
        private const val NOTIFICATION_ID = 1

        /**
         * Two seconds and ten metres.
         *
         * Asking for updates more often than the receiver produces them wastes
         * battery for nothing, and the ten-metre displacement filter means a
         * phone sitting still stops generating updates at all, which is the
         * cheapest possible answer to the drift problem.
         */
        private const val MIN_INTERVAL_MILLIS = 2_000L
        private const val MIN_DISTANCE_METRES = 10.0f
    }
}
