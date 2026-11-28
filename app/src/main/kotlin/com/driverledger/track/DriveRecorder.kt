package com.driverledger.track

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.driverledger.core.money.Miles
import com.driverledger.core.track.DriveMeasurement
import com.driverledger.core.track.DriveTrack
import com.driverledger.core.track.Fix
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Which leg of a trip a recording is meant to fill in. */
enum class DriveLeg {
    /** Unpaid: the drive to the shop or restaurant. */
    PICKUP,

    /** The delivery itself, which is the part the offer pays for. */
    DELIVERY,

    /** Unpaid: the drive away afterwards. */
    RETURN,

    /** Unpaid, and only counted if the driver says so: the drive home. */
    HOME,
}

/** What a recording in progress looks like to the rest of the app. */
data class RecordingState(
    val leg: DriveLeg,
    val tripId: String?,
    val startedAtMillis: Long,
    val measurement: DriveMeasurement,
) {
    val miles: Miles get() = measurement.miles
}

/**
 * The one place that knows whether a drive is being recorded.
 *
 * A process-wide object rather than a bound service, because the only thing
 * the screens need is to read the distance so far and to ask for the recording
 * to stop. Binding would add a lifecycle to get wrong for no gain.
 *
 * Fixes are kept and the whole list is re-measured as each one arrives. That
 * is deliberately not incremental: [DriveTrack] decides whether a step counts
 * by comparing against an anchor that does not advance on a skip, so feeding
 * it everything each time is what makes a slow crawl add up correctly. A
 * half-hour drive is about a thousand fixes, which is nothing to re-measure.
 */
object DriveRecorder {

    private val _state = MutableStateFlow<RecordingState?>(null)

    /** Null when nothing is recording. */
    val state: StateFlow<RecordingState?> = _state.asStateFlow()

    private val fixes = mutableListOf<Fix>()

    val isRecording: Boolean get() = _state.value != null

    /**
     * Whether a recording could start right now, and if not, why in words a
     * driver can act on.
     *
     * The notification permission is treated as required, not optional. The
     * documentation does not say plainly whether a foreground service's
     * notification is still shown when POST_NOTIFICATIONS has been refused,
     * and an app that might be reading GPS with nothing on screen to say so is
     * not something to ship on a maybe. So without it, recording is refused.
     */
    fun blockedReason(context: Context): String? {
        val fine = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        if (!fine) return "Contract Driver Ledger needs permission to read your location."

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val notify = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!notify) {
                return "Allow notifications first. While a drive is recording " +
                    "there has to be a notice on screen saying so, and without " +
                    "permission to show it this will not record."
            }
        }
        return null
    }

    /** Permissions to ask for, in the order they should be requested. */
    fun permissionsNeeded(): Array<String> = buildList {
        add(Manifest.permission.ACCESS_FINE_LOCATION)
        // Requesting fine location without coarse is refused on Android 12 and
        // later, where the system offers the driver the choice between them.
        add(Manifest.permission.ACCESS_COARSE_LOCATION)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            add(Manifest.permission.POST_NOTIFICATIONS)
        }
    }.toTypedArray()

    /**
     * Starts recording, if it is allowed to.
     *
     * Returns the reason it did not start, or null when it did. The service is
     * started from a screen the driver is looking at, which is what lets a
     * location foreground service begin at all: starting one from the
     * background needs ACCESS_BACKGROUND_LOCATION, which this app does not ask
     * for and does not need.
     */
    fun start(context: Context, leg: DriveLeg, tripId: String?): String? {
        blockedReason(context)?.let { return it }
        if (isRecording) return "A drive is already being recorded."

        synchronized(fixes) { fixes.clear() }
        _state.value = RecordingState(
            leg = leg,
            tripId = tripId,
            startedAtMillis = System.currentTimeMillis(),
            measurement = DriveTrack.measure(emptyList()),
        )

        ContextCompat.startForegroundService(
            context,
            Intent(context, DriveRecordingService::class.java)
                .setAction(DriveRecordingService.ACTION_START),
        )
        return null
    }

    /** Stops recording and hands back what was measured, or null if nothing was. */
    fun stop(context: Context): RecordingState? {
        val finished = _state.value
        context.startService(
            Intent(context, DriveRecordingService::class.java)
                .setAction(DriveRecordingService.ACTION_STOP),
        )
        _state.value = null
        synchronized(fixes) { fixes.clear() }
        return finished
    }

    /** Called by the service for each position report the device provides. */
    internal fun onFix(fix: Fix) {
        val current = _state.value ?: return
        val measured = synchronized(fixes) {
            fixes.add(fix)
            DriveTrack.measure(fixes.toList())
        }
        _state.value = current.copy(measurement = measured)
    }

    /** Called by the service when the system stops it from under us. */
    internal fun onServiceStopped() {
        _state.value = null
        synchronized(fixes) { fixes.clear() }
    }
}
