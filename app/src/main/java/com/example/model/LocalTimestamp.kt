package com.example.model

import java.util.Date

/**
 * Lightweight on-device timestamp model replacing Firebase Timestamp
 * while keeping existing date formatting and sorting APIs intact.
 */
data class Timestamp(
    val seconds: Long = System.currentTimeMillis() / 1000L,
    val nanoseconds: Int = 0
) : Comparable<Timestamp> {
    fun toDate(): Date = Date(toEpochMillis())

    fun toEpochMillis(): Long = (seconds * 1000L) + (nanoseconds / 1_000_000L)

    override fun compareTo(other: Timestamp): Int {
        val secCmp = seconds.compareTo(other.seconds)
        return if (secCmp != 0) secCmp else nanoseconds.compareTo(other.nanoseconds)
    }

    companion object {
        fun now(): Timestamp = fromEpochMillis(System.currentTimeMillis())

        fun fromEpochMillis(epochMs: Long): Timestamp {
            val safe = epochMs.coerceAtLeast(0L)
            return Timestamp(
                seconds = safe / 1000L,
                nanoseconds = ((safe % 1000L) * 1_000_000L).toInt()
            )
        }
    }
}
