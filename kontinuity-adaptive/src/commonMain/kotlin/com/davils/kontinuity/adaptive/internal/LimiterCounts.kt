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

package com.davils.kontinuity.adaptive.internal

import com.davils.kontinuity.adaptive.ConcurrencyLimiterSnapshot
import kotlin.concurrent.atomics.AtomicLong
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.incrementAndFetch

internal class LimiterCounts {
    private val admitted = AtomicLong(0L)
    private val rejected = AtomicLong(0L)
    private val outcomes: List<AtomicLong> = Outcome.entries.map { AtomicLong(0L) }

    fun admitted() {
        admitted.incrementAndFetch()
    }

    fun rejected() {
        rejected.incrementAndFetch()
    }

    fun settled(outcome: Outcome) {
        outcomes[outcome.ordinal].incrementAndFetch()
    }

    fun snapshot(limit: Int, inFlight: Int): ConcurrencyLimiterSnapshot = ConcurrencyLimiterSnapshot(
        limit = limit,
        inFlight = inFlight,
        admitted = admitted.load(),
        rejected = rejected.load(),
        succeeded = outcomes[Outcome.Succeeded.ordinal].load(),
        dropped = outcomes[Outcome.Dropped.ordinal].load(),
        ignored = outcomes[Outcome.Ignored.ordinal].load(),
    )
}
