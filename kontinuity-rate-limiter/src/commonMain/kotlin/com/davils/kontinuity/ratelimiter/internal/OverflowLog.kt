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

@file:OptIn(ExperimentalAtomicApi::class, DavilsInternal::class)

package com.davils.kontinuity.ratelimiter.internal

import com.davils.kontinuity.core.log.InstanceLog
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.kheck.LogLevel
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.ExperimentalAtomicApi

private const val KEYS_FULL: String = "The keyed rate limiter is full of keys in use and refuses new keys"

internal class OverflowLog(private val log: InstanceLog, private val maxKeys: Int) {
    private val written: AtomicBoolean = AtomicBoolean(false)

    fun overflowed() {
        if (written.load()) return
        if (written.exchange(true)) return
        log.write(LogLevel.Warn) {
            field(name = MAX_KEYS_KEY, value = maxKeys)
            KEYS_FULL
        }
    }
}
