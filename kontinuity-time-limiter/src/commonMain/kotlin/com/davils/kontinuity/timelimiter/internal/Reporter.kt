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

@file:OptIn(DavilsInternal::class)

package com.davils.kontinuity.timelimiter.internal

import com.davils.kontinuity.core.InstanceName
import com.davils.kontinuity.core.log.InstanceLog
import com.davils.kontinuity.core.telemetry.EventSink
import com.davils.kontinuity.timelimiter.TimeLimiterEvent
import com.davils.kontinuity.timelimiter.TimeLimiterSnapshot
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.kheck.LogLevel
import kotlin.time.Duration

private const val UNNAMED: String = "Throwable"
private const val REJECTED_RECORD: String = "detached_rejected"
private const val DETACHED_FAILED_RECORD: String = "detached_failed"
private const val DETACHED_REJECTED: String =
    "The time limiter refused a call because its detached calls are at their limit"
private const val DETACHED_FAILED: String =
    "A detached call of the time limiter failed after its caller stopped waiting"

internal class Reporter(
    private val name: InstanceName,
    private val sink: EventSink<TimeLimiterEvent>,
    private val meters: LimiterMeters?,
    private val log: InstanceLog,
) {
    private val totals = Totals()

    fun succeeded(elapsed: Duration) {
        counted(CallOutcome.Successful, elapsed)
        sink.emit { TimeLimiterEvent.Succeeded(name, elapsed) }
    }

    fun failed(elapsed: Duration, failure: Throwable) {
        counted(CallOutcome.Failed, elapsed)
        sink.emit { TimeLimiterEvent.Failed(instance = name, duration = elapsed, failureType = typeOf(failure)) }
    }

    fun timedOut(elapsed: Duration, timeout: Duration) {
        counted(CallOutcome.TimedOut, elapsed)
        sink.emit { TimeLimiterEvent.TimedOut(name, timeout) }
    }

    fun cancelled(elapsed: Duration) {
        counted(CallOutcome.Cancelled, elapsed)
    }

    fun rejected(maxDetached: Int) {
        counted(CallOutcome.Rejected, elapsed = null)
        sink.emit { TimeLimiterEvent.DetachedRejected(name, maxDetached) }
        log.writeRepeated(REJECTED_RECORD, LogLevel.Warn) {
            field(name = MAX_DETACHED_KEY, value = maxDetached)
            DETACHED_REJECTED
        }
    }

    fun detachedFailed(failure: Throwable) {
        totals.detachedFailed()
        sink.emit { TimeLimiterEvent.DetachedFailed(name, typeOf(failure)) }
        log.writeRepeated(DETACHED_FAILED_RECORD, LogLevel.Warn) {
            log.failure(this, failure)
            DETACHED_FAILED
        }
    }

    fun detached(inFlight: Int) {
        meters?.detached(inFlight)
    }

    fun snapshot(detachedInFlight: Int): TimeLimiterSnapshot = totals.snapshot(detachedInFlight)

    private fun counted(outcome: CallOutcome, elapsed: Duration?) {
        totals.count(outcome)
        meters?.call(outcome, elapsed)
    }

    private fun typeOf(failure: Throwable): String = failure::class.simpleName ?: UNNAMED
}
