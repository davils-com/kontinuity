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

package com.davils.kontinuity.core.internal.log

import com.davils.kontinuity.core.log.Callback
import com.davils.kore.core.annotation.DavilsInternal
import kotlin.concurrent.atomics.AtomicArray
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.ExperimentalAtomicApi

internal class Notes {
    private val causes: AtomicArray<Throwable?> = AtomicArray(Callback.entries.size) { null }
    private val pending: AtomicBoolean = AtomicBoolean(false)

    val isPending: Boolean get() = pending.load()

    fun note(callback: Callback, cause: Throwable) {
        val isNew = causes.compareAndSetAt(index = callback.ordinal, expectedValue = null, newValue = cause)
        if (isNew) pending.store(true)
    }

    fun drain(action: (Callback, Throwable) -> Unit) {
        if (!pending.exchange(false)) return
        Callback.entries.forEach { callback ->
            causes.exchangeAt(index = callback.ordinal, newValue = null)?.let { cause -> action(callback, cause) }
        }
    }
}
