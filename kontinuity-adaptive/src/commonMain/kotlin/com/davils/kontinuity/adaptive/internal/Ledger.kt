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

package com.davils.kontinuity.adaptive.internal

import kotlin.time.ComparableTimeMark
import kotlin.time.Duration
import kotlin.time.TimeSource

internal class Ledger(window: Duration, private val buckets: Int, timeSource: TimeSource.WithComparableMarks) {
    private val start: ComparableTimeMark = timeSource.markNow()
    private val width: Long = window.inWholeNanoseconds / buckets
    private val epochs: LongArray = LongArray(buckets) { UNUSED }
    private val requests: LongArray = LongArray(buckets)
    private val accepts: LongArray = LongArray(buckets)

    fun count(isAccepted: Boolean) {
        val epoch = epoch()
        val slot = (epoch % buckets).toInt()
        if (epochs[slot] != epoch) {
            epochs[slot] = epoch
            requests[slot] = 0L
            accepts[slot] = 0L
        }
        requests[slot] += 1L
        if (isAccepted) accepts[slot] += 1L
    }

    fun totals(): LedgerTotals {
        val oldest = epoch() - buckets
        var requested = 0L
        var accepted = 0L
        for (slot in 0 until buckets) {
            val isCurrent = epochs[slot] > oldest
            if (isCurrent) {
                requested += requests[slot]
                accepted += accepts[slot]
            }
        }
        return LedgerTotals(requests = requested, accepts = accepted)
    }

    private fun epoch(): Long = start.elapsedNow().inWholeNanoseconds / width

    private companion object {
        const val UNUSED: Long = -1L
    }
}
