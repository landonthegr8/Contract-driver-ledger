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
import com.driverledger.DriverLedgerApplication
import com.driverledger.MainActivity
import com.driverledger.core.track.Fix
import com.driverledger.data.LedgerRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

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

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var locationManager: LocationManager? = null

    /**
     * Writing the tally down as the shift goes on.
     *
     * A ten-minute leg held in memory and lost to a killed service is an
     * annoyance. Twelve hours of shift mileage lost the same way is the
     * driver's whole day of deduction, so a whole-shift recording is saved
     * every half-minute and again when it stops.
     */
    private var saving: Job? = null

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
            // A whole shift is measured far more gently than one leg of a
            // trip. Twelve hours at a leg's sampling rate would cost a
            // noticeable part of the battery, and for adding up a long drive
            // speed is sampled often enough that the gaps average out rather
            // than accumulate, which is the whole advantage of measuring it
            // instead of comparing positions.
            val wholeShift = DriveRecorder.state.value?.isWholeShift == true
            manager.requestLocationUpdates(
                LocationManager.GPS_PROVIDER,
                if (wholeShift) SHIFT_INTERVAL_MILLIS else MIN_INTERVAL_MILLIS,
                // NO displacement filter, deliberately, and this matters.
                //
                // Asking only for fixes that have moved ten metres sounds
                // frugal and is actively harmful: standing still, the only
                // thing that ever moves the reported position ten metres is
                // noise, so the filter hands over precisely the readings that
                // are wrong and withholds the ones saying nothing happened.
                // Sampling on time instead means a parked car reports a speed
                // of nothing, over and over, and nothing is what gets added.
                0.0f,
                listener,
            )
            if (wholeShift) startSavingTheTally()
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
                // The important one. The receiver works this out from Doppler
                // shift in the satellite signal rather than by comparing one
                // position with the last, so its error does not grow with
                // position noise and does not accumulate. Measuring by
                // comparing positions read FORTY PER CENT OVER on a real
                // twenty-five mile drive.
                speedMetresPerSecond = if (location.hasSpeed()) {
                    location.speed.toDouble()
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

    /**
     * Saves whatever has been measured since the last save, over and over.
     *
     * Only the distance since last time is written, never the running total:
     * the total would undo miles a trip had claimed, and would wipe the lot
     * if the measuring ever began again from nothing.
     */
    private fun startSavingTheTally() {
        saving?.cancel()
        saving = scope.launch {
            while (isActive) {
                delay(SAVE_EVERY_MILLIS)
                saveWhatHasNotBeenSaved()
            }
        }
    }

    private suspend fun saveWhatHasNotBeenSaved() {
        val state = DriveRecorder.state.value ?: return
        val shiftId = state.shiftId ?: return
        val unsaved = DriveRecorder.takeUnsavedDistance()
        if (!unsaved.isPositive) return
        repository().addShiftMiles(shiftId, unsaved, state.measurement)
    }

    private fun repository(): LedgerRepository =
        (applicationContext as DriverLedgerApplication).repository

    private fun stopRecording() {
        // The last stretch, before anything is torn down. Taking it after the
        // recorder has been cleared would come back empty.
        saving?.cancel()
        saving = null
        if (DriveRecorder.state.value?.isWholeShift == true) {
            runBlocking { saveWhatHasNotBeenSaved() }
        }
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
        saving?.cancel()
        saving = null
        scope.cancel()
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

        /**
         * Ten seconds and twenty-five metres, for a recording that runs all
         * day.
         *
         * Twelve hours at the per-leg rate is a real bite out of a battery,
         * and for totalling a long drive this is plenty. It reads very
         * slightly shorter over tight bends, which is the direction this app
         * errs in everywhere else as well.
         */
        private const val SHIFT_INTERVAL_MILLIS = 10_000L

        /** How often a whole-shift recording is written to the database. */
        private const val SAVE_EVERY_MILLIS = 30_000L
    }
}
