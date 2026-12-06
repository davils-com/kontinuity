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

package com.davils.kontinuity.circuitbreaker.internal

import com.davils.kontinuity.circuitbreaker.CircuitBreakerEvent
import com.davils.kontinuity.circuitbreaker.CircuitState
import com.davils.kontinuity.core.InstanceName
import com.davils.kontinuity.core.log.InstanceLog
import com.davils.kontinuity.core.telemetry.EventSink
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.kheck.LogLevel

private const val FAILURE_RATE_RECORD: String = "failure_rate_exceeded"
private const val SLOW_CALL_RATE_RECORD: String = "slow_call_rate_exceeded"
private const val STATE_CHANGED: String = "The circuit breaker changed its state"
private const val RESET: String = "The circuit breaker was reset"
private const val FAILURE_RATE_EXCEEDED: String = "The failure rate of the circuit breaker reached its threshold"
private const val SLOW_CALL_RATE_EXCEEDED: String = "The slow call rate of the circuit breaker reached its threshold"

internal class Reporter(
    private val name: InstanceName,
    private val sink: EventSink<CircuitBreakerEvent>,
    private val meters: BreakerMeters?,
    val log: InstanceLog,
) {
    fun settled(settlement: Settlement) {
        when (settlement) {
            is Settlement.Recorded -> {
                recorded(settlement)
            }

            is Settlement.Ignored -> {
                meters?.call(BreakerMeters.IGNORED, settlement.duration)
                sink.emit { CircuitBreakerEvent.Ignored(name, settlement.duration) }
            }

            Settlement.Released -> {
                meters?.call(BreakerMeters.RELEASED, duration = null)
                sink.emit { CircuitBreakerEvent.Released(name) }
            }
        }
    }

    fun notPermitted(state: CircuitState) {
        meters?.call(BreakerMeters.NOT_PERMITTED, duration = null)
        sink.emit { CircuitBreakerEvent.NotPermitted(name, state) }
    }

    fun changed(changes: Changes) {
        changes.forEachFailureRate(::failureRateExceeded)
        changes.forEachSlowCallRate(::slowCallRateExceeded)
        changes.forEachTransition(::transitioned)
        changes.ifReset(::reset)
        log.flush()
    }

    fun window(failureRate: Double, slowCallRate: Double, bufferedCalls: Int) {
        meters?.window(failureRate = failureRate, slowCallRate = slowCallRate, bufferedCalls = bufferedCalls)
    }

    private fun failureRateExceeded(rate: Double) {
        sink.emit { CircuitBreakerEvent.FailureRateExceeded(name, rate) }
        log.writeRepeated(FAILURE_RATE_RECORD, LogLevel.Warn) {
            field(name = FAILURE_RATE_KEY, value = rate)
            FAILURE_RATE_EXCEEDED
        }
    }

    private fun slowCallRateExceeded(rate: Double) {
        sink.emit { CircuitBreakerEvent.SlowCallRateExceeded(name, rate) }
        log.writeRepeated(SLOW_CALL_RATE_RECORD, LogLevel.Warn) {
            field(name = SLOW_CALL_RATE_KEY, value = rate)
            SLOW_CALL_RATE_EXCEEDED
        }
    }

    private fun transitioned(transition: Changes.Transition) {
        val from = transition.from
        val to = transition.to
        meters?.transition(from = from, to = to, generation = transition.generation)
        sink.emit { CircuitBreakerEvent.StateChanged(name, from, to) }
        log.write(levelOf(to)) {
            field(name = FROM_STATE_KEY, value = from.name)
            field(name = TO_STATE_KEY, value = to.name)
            field(name = GENERATION_KEY, value = transition.generation)
            field(name = FAILURE_RATE_KEY, value = transition.failureRate)
            field(name = SLOW_CALL_RATE_KEY, value = transition.slowCallRate)
            STATE_CHANGED
        }
    }

    private fun reset() {
        sink.emit { CircuitBreakerEvent.Reset(name) }
        log.write(LogLevel.Info) { RESET }
    }

    private fun levelOf(state: CircuitState): LogLevel = when (state) {
        CircuitState.Open, CircuitState.ForcedOpen -> LogLevel.Warn
        CircuitState.Closed, CircuitState.HalfOpen, CircuitState.MetricsOnly, CircuitState.Disabled -> LogLevel.Info
    }

    private fun recorded(settlement: Settlement.Recorded) {
        val outcome = settlement.outcome
        val isFailure = outcome.isFailure
        meters?.call(kindOf(isFailure), settlement.duration)
        sink.emit { eventOf(settlement) }
    }

    private fun eventOf(settlement: Settlement.Recorded): CircuitBreakerEvent {
        val outcome = settlement.outcome
        if (!outcome.isFailure) return CircuitBreakerEvent.Succeeded(name, settlement.duration, outcome.isSlow)
        return CircuitBreakerEvent.Failed(
            instance = name,
            duration = settlement.duration,
            isSlow = outcome.isSlow,
            failureType = settlement.failureType,
        )
    }

    private fun kindOf(isFailure: Boolean): String {
        if (isFailure) return BreakerMeters.FAILED
        return BreakerMeters.SUCCESSFUL
    }
}
