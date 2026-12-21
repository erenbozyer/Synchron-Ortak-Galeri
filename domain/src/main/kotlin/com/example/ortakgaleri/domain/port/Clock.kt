package com.example.ortakgaleri.domain.port

import java.time.Instant

/** Time source port. Every time-dependent domain decision must use this port. */
fun interface Clock {
    fun now(): Instant
}
