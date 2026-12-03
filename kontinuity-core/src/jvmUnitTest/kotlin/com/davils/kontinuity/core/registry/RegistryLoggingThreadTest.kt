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

package com.davils.kontinuity.core.registry

import com.davils.kontinuity.core.ResilienceKind
import com.davils.kontinuity.core.environment
import com.davils.kontinuity.core.fixture.Probe
import com.davils.kontinuity.core.fixture.ProbeConfig
import com.davils.kontinuity.core.fixture.ProbeRegistryBuilder
import com.davils.kontinuity.testing.RecordingLogger
import com.davils.kore.core.annotation.DavilsInternal
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

private const val NAME: String = "payments"
private const val OTHER: String = "orders"
private const val FULL: String = "A registry is full and refused a new instance"
private const val TIMEOUT_SECONDS: Long = 10L

private fun <T> fromAnotherThread(read: () -> T): T =
    CompletableFuture.supplyAsync { read() }.get(TIMEOUT_SECONDS, TimeUnit.SECONDS)

class RegistryLoggingThreadTest : FunSpec({
    test("a full registry writes its refusal while another thread can read the registry") {
        val held = AtomicReference<Instances<ProbeConfig, Probe>?>(null)
        val seen = ConcurrentLinkedQueue<Probe>()
        val logger = RecordingLogger(
            onRecord = { record ->
                val isFull = record.message == FULL
                if (isFull) fromAnotherThread { held.get()?.find(NAME) }?.let { probe -> seen += probe }
            },
        )
        val logged = environment { logging { this.logger = logger } }
        val builder = ProbeRegistryBuilder()
        builder.limits { maximumInstances = 1 }
        val registry = Instances(
            kind = ResilienceKind.Hedge,
            settings = builder.build(),
            environment = logged,
            create = ::Probe,
        )
        held.set(registry)
        registry.getOrCreate(name = NAME, config = ProbeConfig.BuiltIn)
        shouldThrow<InstanceLimitException> { registry.getOrCreate(name = OTHER, config = ProbeConfig.BuiltIn) }
        seen.map { probe -> probe.name.value } shouldContainExactly listOf(NAME)
        logged.loggingFailures shouldBe 0L
    }
})
