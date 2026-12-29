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

package com.davils.kontinuity.core

import com.davils.kontinuity.core.telemetry.SecureEntropy
import com.davils.kore.core.annotation.DavilsInternal
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.shouldBe
import java.lang.module.ModuleDescriptor

private const val MODULE_NAME: String = "com.davils.kontinuity.core"

private val modulesOfKontinuity: Set<String> = setOf(
    "com.davils.kontinuity.adaptive",
    "com.davils.kontinuity.bulkhead",
    "com.davils.kontinuity.cache",
    "com.davils.kontinuity.circuitbreaker",
    "com.davils.kontinuity.hedge",
    "com.davils.kontinuity.policy",
    "com.davils.kontinuity.ratelimiter",
    "com.davils.kontinuity.retry",
    "com.davils.kontinuity.timelimiter",
)

private fun exports(): Set<ModuleDescriptor.Exports> {
    val loader: ClassLoader = Environment::class.java.classLoader
    val locations = loader.getResources("module-info.class").toList()
    val descriptors = locations.map { url -> url.openStream().use(ModuleDescriptor::read) }
    val copies = descriptors.filter { candidate -> candidate.name() == MODULE_NAME }
    val exports = copies.map { descriptor -> descriptor.exports() }
    return exports.distinct().single()
}

class ModuleExportsTest : FunSpec({
    context("the Java module of kontinuity-core") {
        test("exports the packages with public API to every module") {
            val open = exports().filterNot { export -> export.isQualified }
            open.map { export -> export.source() } shouldContain Environment::class.java.packageName
        }

        test("exports the telemetry the modules share to the modules of kontinuity only") {
            val telemetry = SecureEntropy::class.java.packageName
            val export = exports().single { candidate -> candidate.source() == telemetry }
            export.targets() shouldBe modulesOfKontinuity
        }

        test("exports no internal package") {
            exports().none { export -> "internal" in export.source() } shouldBe true
        }
    }
})
