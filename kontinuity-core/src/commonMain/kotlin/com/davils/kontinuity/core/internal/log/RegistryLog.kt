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

package com.davils.kontinuity.core.internal.log

import com.davils.kontinuity.core.InstanceName
import com.davils.kontinuity.core.ResilienceKind
import com.davils.kontinuity.core.log.INSTANCE_KEY
import com.davils.kore.kheck.LogLevel
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.ExperimentalAtomicApi

private const val ADDED: String = "An instance was added to a registry"
private const val REMOVED: String = "An instance was removed from a registry"
private const val REPLACED: String = "An instance of a registry was replaced"
private const val LIMIT_REACHED: String = "A registry is full and refused a new instance"

internal class RegistryLog(private val writer: LogWriter, private val kind: ResilienceKind) {
    private val fullWritten = AtomicBoolean(false)

    fun added(name: InstanceName) {
        changed(name, ADDED)
    }

    fun removed(name: InstanceName) {
        changed(name, REMOVED)
    }

    fun replaced(name: InstanceName) {
        changed(name, REPLACED)
    }

    fun limitReached(maximum: Int) {
        if (!writer.isActive || fullWritten.exchange(true)) return
        writer.writeToRegistry(LogLevel.Warn) {
            field(name = KIND_KEY, value = kind.id)
            field(name = MAX_INSTANCES_KEY, value = maximum)
            LIMIT_REACHED
        }
    }

    private fun changed(name: InstanceName, message: String) {
        writer.writeToRegistry(LogLevel.Debug) {
            field(name = INSTANCE_KEY, value = name.value)
            field(name = KIND_KEY, value = kind.id)
            message
        }
    }
}
