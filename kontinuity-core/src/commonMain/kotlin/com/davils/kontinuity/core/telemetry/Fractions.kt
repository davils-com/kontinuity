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

package com.davils.kontinuity.core.telemetry

import com.davils.konfetti.core.bus.Entropy
import com.davils.kontinuity.core.log.Callback
import com.davils.kontinuity.core.log.InstanceLog
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.failure.isolated
import com.davils.kore.core.random.SecureEntropy as PlatformEntropy
import com.davils.kore.core.random.nextFraction as fractionOf

/**
 * Returns a uniform random fraction in `[0, 1)` from 53 bits of this entropy.
 *
 * A failing entropy is contained: the fraction then comes from [SecureEntropy]. Fatal errors are rethrown.
 *
 * @receiver the entropy, which may be foreign code.
 * @return the fraction.
 * @since 1.0.0
 */
@DavilsInternal
public fun Entropy.nextFraction(): Double = drawnFraction(entropy = this, log = null)

/**
 * Returns a uniform random fraction in `[0, 1)` from 53 bits of this entropy, as [nextFraction] does, and notes the
 * first failure of the entropy in [log] without writing it, so that it may be called under a lock; the caller flushes
 * [log] once it holds no lock.
 *
 * @receiver the entropy, which may be foreign code.
 * @param log the log of the instance that draws the fraction.
 * @return the fraction.
 * @since 1.3.0
 */
@DavilsInternal
public fun Entropy.nextFraction(log: InstanceLog): Double = drawnFraction(entropy = this, log = log)

private fun drawnFraction(entropy: Entropy, log: InstanceLog?): Double {
    val drawn = isolated { entropy.fractionOf() }
    val problem = drawn.exceptionOrNull() ?: return drawn.getOrThrow()
    log?.noted(Callback.Entropy, problem)
    return PlatformEntropy.fractionOf()
}
