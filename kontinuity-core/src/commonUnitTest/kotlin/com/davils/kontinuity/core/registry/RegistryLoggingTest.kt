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

import com.davils.kontinuity.core.Environment
import com.davils.kontinuity.core.InstanceName
import com.davils.kontinuity.core.ResilienceKind
import com.davils.kontinuity.core.environment
import com.davils.kontinuity.core.fixture.Probe
import com.davils.kontinuity.core.fixture.ProbeConfig
import com.davils.kontinuity.core.fixture.ProbeRegistryBuilder
import com.davils.kontinuity.testing.RecordingLogger
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.kheck.LogLevel
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe

private const val NAME: String = "payments"
private const val OTHER: String = "orders"
private const val ADDED: String = "An instance was added to a registry"
private const val REMOVED: String = "An instance was removed from a registry"
private const val REPLACED: String = "An instance of a registry was replaced"
private const val FULL: String = "A registry is full and refused a new instance"
private const val INSTANCES: Int = 1_000

private fun registryOf(environment: Environment, maximum: Int = INSTANCES): Instances<ProbeConfig, Probe> {
    val builder = ProbeRegistryBuilder()
    builder.limits { maximumInstances = maximum }
    return Instances(
        kind = ResilienceKind.Hedge,
        settings = builder.build(),
        environment = environment,
        create = ::Probe,
    )
}

private fun probe(name: String): Probe = Probe(InstanceName.of(name), ProbeConfig.BuiltIn)

class RegistryLoggingTest : FunSpec({
    test("additions, removals and replacements are logged at debug level by name and kind") {
        val logger = RecordingLogger()
        val registry = registryOf(environment { logging { this.logger = logger } })
        registry.getOrCreate(name = NAME, config = ProbeConfig.BuiltIn)
        registry.getOrCreate(name = NAME, config = ProbeConfig.BuiltIn)
        registry.replace(probe(NAME))
        registry.replace(probe(OTHER))
        registry.remove(NAME)
        registry.remove(NAME)
        logger.messages shouldContainExactly listOf(ADDED, REPLACED, ADDED, REMOVED)
        logger.records.forEach { record ->
            record.level shouldBe LogLevel.Debug
            record.logger shouldBe "kontinuity.registry"
            record.text("kontinuity.kind") shouldBe "hedge"
        }
        logger.records.map { record -> record.text("kontinuity.instance") } shouldContainExactly
            listOf(NAME, NAME, OTHER, NAME)
    }

    test("a full registry logs its first refusal as a warning after it released its lock") {
        val logger = RecordingLogger()
        val registry = registryOf(environment { logging { this.logger = logger } }, maximum = 1)
        registry.getOrCreate(name = NAME, config = ProbeConfig.BuiltIn)
        shouldThrow<InstanceLimitException> { registry.getOrCreate(name = OTHER, config = ProbeConfig.BuiltIn) }
        shouldThrow<InstanceLimitException> { registry.replace(probe(OTHER)) }
        registry.find(OTHER) shouldBe null
        val refusal = logger.single(FULL)
        refusal.level shouldBe LogLevel.Warn
        refusal.number("kontinuity.registry.max_instances") shouldBe 1L
    }

    test("a full registry without logging writes and counts nothing") {
        val quiet = environment { }
        val registry = registryOf(quiet, maximum = 1)
        registry.getOrCreate(name = NAME, config = ProbeConfig.BuiltIn)
        shouldThrow<InstanceLimitException> { registry.getOrCreate(name = OTHER, config = ProbeConfig.BuiltIn) }
        quiet.loggingSkipped shouldBe 0L
    }

    test("a logger that adds to its registry from inside a record does not recurse") {
        val registries = ArrayDeque<Instances<ProbeConfig, Probe>>()
        val logger = RecordingLogger(
            onRecord = { record ->
                val again = "${record.text("kontinuity.instance").orEmpty()}-again"
                registries.first().getOrCreate(name = again, config = ProbeConfig.BuiltIn)
            },
        )
        val environment = environment { logging { this.logger = logger } }
        registries.addLast(registryOf(environment))
        val registry = registries.first()
        registry.getOrCreate(name = NAME, config = ProbeConfig.BuiltIn)
        logger.messages shouldContainExactly listOf(ADDED)
        registry.find("$NAME-again").shouldNotBeNull()
        environment.loggingSkipped shouldBe 1L
    }

    test("creating many instances asks the logger for one child only") {
        val logger = RecordingLogger(threshold = LogLevel.Info)
        val registry = registryOf(environment { logging { this.logger = logger } })
        repeat(INSTANCES) { index -> registry.getOrCreate(name = "probe-$index", config = ProbeConfig.BuiltIn) }
        logger.children shouldBe 1L
        registry.all.size shouldBe INSTANCES
    }

    test("a logger that throws while a registry writes to it is contained and counted") {
        val environment = environment {
            logging {
                logger = RecordingLogger(
                    failure = { IllegalStateException(FULL) },
                )
            }
        }
        val registry = registryOf(environment)
        registry.getOrCreate(name = NAME, config = ProbeConfig.BuiltIn)
        registry.remove(NAME)
        environment.loggingFailures shouldBe 2L
        registry.find(NAME) shouldBe null
    }
})
