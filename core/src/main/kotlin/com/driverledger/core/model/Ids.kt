package com.driverledger.core.model

import java.util.UUID

/**
 * Record identifiers are opaque strings, generated on the device.
 *
 * They are random UUIDs rather than counting numbers so that two devices, or a
 * restored backup and a live database, can never hand out the same id for two
 * different records. Nothing about a driver is encoded in them.
 */
object Ids {
    fun newId(): String = UUID.randomUUID().toString()
}
