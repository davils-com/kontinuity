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

package com.davils.kontinuity.circuitbreaker.internal

import com.davils.kollect.core.meterRegistry
import com.davils.kontinuity.circuitbreaker.CircuitState
import com.davils.kontinuity.circuitbreaker.fixture.activeState
import com.davils.kontinuity.circuitbreaker.fixture.sum
import com.davils.kontinuity.core.InstanceName
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

private const val NAME: String = "payments"
private const val STATE: String = "kontinuity.circuit_breaker.state"
private const val TRANSITIONS: String = "kontinuity.circuit_breaker.transitions"

class BreakerMetersTest : FunSpec({
    test("the state shows the newest transition when an older one is reported after it") {
        val registry = meterRegistry()
        val meters = BreakerMeters(registry, InstanceName.of(NAME))

        meters.transition(from = CircuitState.Open, to = CircuitState.HalfOpen, generation = 2L)
        meters.transition(from = CircuitState.Closed, to = CircuitState.Open, generation = 1L)

        registry.activeState(STATE, NAME) shouldBe CircuitState.HalfOpen.ordinal
        registry.sum(TRANSITIONS, NAME, CircuitState.Closed.name, CircuitState.Open.name) shouldBe 1.0
        registry.sum(TRANSITIONS, NAME, CircuitState.Open.name, CircuitState.HalfOpen.name) shouldBe 1.0
    }
})
