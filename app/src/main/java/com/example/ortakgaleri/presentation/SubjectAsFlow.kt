package com.example.ortakgaleri.presentation

import com.example.ortakgaleri.domain.observer.Observer
import com.example.ortakgaleri.domain.observer.Subject
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.channels.trySendBlocking
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

/**
 * UI/Observer adapter: bridges the domain's synchronous [Subject] to a cold
 * [Flow] using `callbackFlow` + `awaitClose`.
 *
 * - The flow subscribes to the Subject when collection starts.
 * - Cancelling the collector runs `awaitClose` and unsubscribes, so no
 *   observer leak survives a destroyed screen/session.
 * - Events are delivered with `trySendBlocking` so a burst of notifications is
 *   never silently dropped by the callback buffer.
 */
fun <T> Subject<T>.asFlow(): Flow<T> = callbackFlow {
    val subscription = subscribe(Observer { event ->
        trySendBlocking(event)
    })
    awaitClose { subscription.unsubscribe() }
}
