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

package com.davils.kontinuity.adaptive.internal

import com.davils.kontinuity.adaptive.ConcurrencyLimiterEvent
import com.davils.kontinuity.core.InstanceName
import com.davils.kontinuity.core.log.InstanceLog
import com.davils.kontinuity.core.telemetry.EventSink
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.concurrency.Criticality
import com.davils.kore.kheck.LogLevel
import kotlin.time.Duration

private const val LIMIT_CHANGED: String = "The concurrency limiter changed its limit"

internal class LimiterReporter(
    private val name: InstanceName,
    private val sink: EventSink<ConcurrencyLimiterEvent>,
    private val meters: LimiterMeters?,
    val log: InstanceLog,
    private val inFlight: () -> Int,
) {
    fun admitted(criticality: Criticality) {
        val target = meters ?: return
        target.admitted(criticality)
        target.inFlight(inFlight)
    }

    fun rejected(criticality: Criticality, limit: Int, seen: Int) {
        meters?.rejected(criticality)
        sink.emit {
            ConcurrencyLimiterEvent.Rejected(instance = name, criticality = criticality, limit = limit, inFlight = seen)
        }
    }

    fun settled(outcome: Outcome, criticality: Criticality, duration: Duration) {
        val target = meters ?: return
        target.settled(outcome = outcome, criticality = criticality, duration = duration)
        target.inFlight(inFlight)
    }

    fun limit(value: Int) {
        meters?.limit(value)
    }

    fun changed(change: LimitChange) {
        meters?.limit(change.limit)
        sink.emit {
            ConcurrencyLimiterEvent.LimitChanged(instance = name, previous = change.previous, limit = change.limit)
        }
        log.write(LogLevel.Debug) {
            field(name = PREVIOUS_LIMIT_KEY, value = change.previous)
            field(name = LIMIT_KEY, value = change.limit)
            LIMIT_CHANGED
        }
    }
}
