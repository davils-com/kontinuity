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

package com.davils.kontinuity.ratelimiter.internal

import kotlin.concurrent.atomics.AtomicLong
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.plusAssign

internal class Totals {
    private val acquiredCount = AtomicLong(0L)
    private val rejectedCount = AtomicLong(0L)
    private val cancelledCount = AtomicLong(0L)
    private val grantedPermits = AtomicLong(0L)

    val acquired: Long get() = acquiredCount.load()

    val rejected: Long get() = rejectedCount.load()

    val cancelled: Long get() = cancelledCount.load()

    val permitsGranted: Long get() = grantedPermits.load()

    fun acquired(permits: Int) {
        grantedPermits += permits.toLong()
        acquiredCount += 1L
    }

    fun rejected() {
        rejectedCount += 1L
    }

    fun cancelled() {
        cancelledCount += 1L
    }
}
