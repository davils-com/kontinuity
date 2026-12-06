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

import com.davils.kontinuity.adaptive.ThrottleEvent
import com.davils.kontinuity.core.InstanceName
import com.davils.kontinuity.core.log.InstanceLog
import com.davils.kontinuity.core.telemetry.EventSink
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.concurrency.Criticality
import com.davils.kore.kheck.LogLevel

private const val STARTED: String = "The throttle started to reject calls locally"
private const val STOPPED: String = "The throttle stopped rejecting calls locally"
private const val STARTED_RECORD: String = "throttle.started"
private const val STOPPED_RECORD: String = "throttle.stopped"

internal class ThrottleReporter(
    private val name: InstanceName,
    private val sink: EventSink<ThrottleEvent>,
    private val meters: ThrottleMeters?,
    val log: InstanceLog,
) {
    fun read(reading: Reading) {
        meters?.probability(reading.probability)
        when (reading.transition) {
            Transition.None -> Unit
            Transition.Started -> started(reading.probability)
            Transition.Stopped -> stopped()
        }
    }

    fun throttled(criticality: Criticality, probability: Double) {
        meters?.throttled()
        sink.emit { ThrottleEvent.Throttled(instance = name, criticality = criticality, probability = probability) }
    }

    fun settled(verdict: Verdict) {
        meters?.settled(verdict)
    }

    private fun started(probability: Double) {
        sink.emit { ThrottleEvent.Started(name, probability) }
        log.writeRepeated(record = STARTED_RECORD, level = LogLevel.Info) {
            field(name = PROBABILITY_KEY, value = probability)
            STARTED
        }
    }

    private fun stopped() {
        sink.emit { ThrottleEvent.Stopped(name) }
        log.writeRepeated(record = STOPPED_RECORD, level = LogLevel.Info) { STOPPED }
    }
}
