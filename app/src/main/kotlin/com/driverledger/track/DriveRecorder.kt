package com.driverledger.track

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.driverledger.core.money.Miles
import com.driverledger.core.track.DriveLeg
import com.driverledger.core.track.DriveMeasurement
import com.driverledger.core.track.DriveTrack
import com.driverledger.core.track.Fix
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** What a recording in progress looks like to the rest of the app. */
data class RecordingState(
    /**
     * Which drive of a trip this is, or null when it is not part of one.
     *
     * Null is a real case, not a missing value: a run taken purely to check
     * the measuring against an odometer belongs to no trip and no leg, and
     * that is the whole point of it.
     */
    val leg: DriveLeg?,
    val tripId: String?,

    /**
     * The shift this is measuring for, when it is measuring for one.
     *
     * Set only by a recording that begins when the driver starts a shift and
     * runs until they end it. Null for a single leg of a trip, and null for a
     * run taken purely to check the measuring.
     */
    val shiftId: String? = null,

    val startedAtMillis: Long,
    val measurement: DriveMeasurement,
) {
    val miles: Miles get() = measurement.miles

    /** True for the long recording that runs for a whole shift. */
    val isWholeShift: Boolean get() = shiftId != null && leg == null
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

    /**
     * How much of what has been measured is already written down.
     *
     * A whole-shift recording is saved to the database every half-minute or
     * so, and what gets saved is the distance measured *since the last time*,
     * never the running total. The total would overwrite miles a trip had
     * claimed, and would wipe hours of driving if the system killed the
     * service and the measuring began again at nothing.
     */
    private var handedOver: Miles = Miles.ZERO

    /**
     * The distance measured since this was last called, and nothing twice.
     *
     * Reading it is what marks it written down, so only whatever is about to
     * save it may call it. **Call it before [stop]**: stopping clears the
     * measurement, and a take afterwards would come back empty and quietly
     * lose the last half-minute of driving.
     */
    fun takeUnsavedDistance(): Miles {
        synchronized(fixes) {
            val measured = _state.value?.measurement?.miles ?: return Miles.ZERO
            if (measured <= handedOver) return Miles.ZERO
            val unsaved = measured - handedOver
            handedOver = measured
            return unsaved
        }
    }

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
    fun start(
        context: Context,
        leg: DriveLeg?,
        tripId: String?,
        shiftId: String? = null,
    ): String? {
        blockedReason(context)?.let { return it }
        if (isRecording) return "A drive is already being recorded."

        synchronized(fixes) {
            fixes.clear()
            handedOver = Miles.ZERO
        }
        _state.value = RecordingState(
            leg = leg,
            tripId = tripId,
            shiftId = shiftId,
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
        // Whatever has not been written down yet is still the caller's to
        // save; clearing it here would silently drop the last half-minute.
        context.startService(
            Intent(context, DriveRecordingService::class.java)
                .setAction(DriveRecordingService.ACTION_STOP),
        )
        _state.value = null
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
        synchronized(fixes) {
            fixes.clear()
            handedOver = Miles.ZERO
        }
    }
}
