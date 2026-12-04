/*
 * Copyright 2026 Davils
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

@file:OptIn(ExperimentalAtomicApi::class)

package com.davils.kontinuity.testing

import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.AtomicLong
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.decrementAndFetch
import kotlin.concurrent.atomics.incrementAndFetch
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours

/**
 * A model of a service that saturates, for convergence tests of adaptive limits in virtual time: [capacity] servers
 * handle one call each for [baseLatency], up to [queueCapacity] further calls wait for a server in first-in,
 * first-out order, and every call beyond that is shed at once with a [ServiceSaturatedException].
 *
 * Below its capacity every call takes [baseLatency]; above it the latency grows with the queue, and once the queue is
 * full the service sheds, as a server with a bounded accept queue does. The best limit of the calls in flight is
 * therefore [capacity]: fewer leave servers idle, more only queue. The service waits with `delay`, so the test
 * scheduler of Kotest drives it in virtual time; it is safe to call from many coroutines at once.
 *
 * @property capacity the servers, from 1 to [HARD_CAPACITY].
 * @property baseLatency how long a server handles one call, from zero to [HARD_LATENCY].
 * @property queueCapacity how many calls may wait for a server, from 0 to [HARD_CAPACITY]; 0 by default.
 * @throws IllegalArgumentException if a value is out of its bounds.
 * @since 1.4.0
 */
public class SaturatingService(
    public val capacity: Int,
    public val baseLatency: Duration,
    public val queueCapacity: Int = 0,
) {
    private val servers: Semaphore
    private val occupancy = AtomicInt(0)
    private val servedCalls = AtomicLong(0L)
    private val shedCalls = AtomicLong(0L)

    init {
        require(capacity in 1..HARD_CAPACITY) { "The capacity of a saturating service must be from 1 to 100,000" }
        require(queueCapacity in 0..HARD_CAPACITY) {
            "The queue of a saturating service must hold from 0 to 100,000 calls"
        }
        require(baseLatency >= Duration.ZERO && baseLatency <= HARD_LATENCY) {
            "The base latency of a saturating service must be from zero to one hour"
        }
        servers = Semaphore(capacity)
    }

    /**
     * The calls that are being handled or wait for a server right now.
     *
     * @since 1.4.0
     */
    public val occupied: Int get() = occupancy.load()

    /**
     * How many calls the service handled to the end.
     *
     * @since 1.4.0
     */
    public val served: Long get() = servedCalls.load()

    /**
     * How many calls the service shed because its servers and its queue were full.
     *
     * @since 1.4.0
     */
    public val shed: Long get() = shedCalls.load()

    /**
     * Handles one call: waits for a server if all are busy, then takes [baseLatency].
     *
     * @throws ServiceSaturatedException if every server is busy and the queue is full; the call is shed at once.
     * @since 1.4.0
     */
    public suspend fun call() {
        admit()
        try {
            servers.withPermit { delay(baseLatency) }
        } finally {
            occupancy.decrementAndFetch()
        }
        servedCalls.incrementAndFetch()
    }

    /**
     * Shows the capacity, the latency and the queue.
     *
     * @return the service as text.
     * @since 1.4.0
     */
    override fun toString(): String =
        "SaturatingService(capacity=$capacity, baseLatency=$baseLatency, queueCapacity=$queueCapacity)"

    private fun admit() {
        val bound = capacity + queueCapacity
        while (true) {
            val seen = occupancy.load()
            if (seen >= bound) throw shedOne()
            if (occupancy.compareAndSet(expectedValue = seen, newValue = seen + 1)) return
        }
    }

    private fun shedOne(): ServiceSaturatedException {
        shedCalls.incrementAndFetch()
        return ServiceSaturatedException()
    }

    /**
     * The bounds of a saturating service.
     *
     * @since 1.4.0
     */
    public companion object {
        /**
         * The most servers and the longest queue: 100,000.
         *
         * @since 1.4.0
         */
        public const val HARD_CAPACITY: Int = 100_000

        /**
         * The longest base latency: one hour.
         *
         * @since 1.4.0
         */
        public val HARD_LATENCY: Duration = 1.hours
    }
}
