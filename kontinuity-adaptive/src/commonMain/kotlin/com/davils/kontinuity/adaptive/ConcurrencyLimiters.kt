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

package com.davils.kontinuity.adaptive

import com.davils.kontinuity.core.Environment
import com.davils.kontinuity.core.InstanceName
import com.davils.kontinuity.core.through
import kotlinx.coroutines.flow.Flow

/**
 * Builds validated criticality shares that start from [base] and change what [configure] sets.
 *
 * @param base the shares every share starts from; [CriticalityShares.Default] by default.
 * @param configure changes what differs from [base].
 * @return the shares.
 * @throws com.davils.kore.core.validation.report.ValidationException if a share is out of its bounds or falls as the
 *   criticality rises; the report names every problem.
 * @since 1.4.0
 */
public fun criticalityShares(
    base: CriticalityShares = CriticalityShares.Default,
    configure: CriticalitySharesBuilder.() -> Unit,
): CriticalityShares {
    val builder = CriticalitySharesBuilder()
    builder.from(base)
    builder.configure()
    return builder.build()
}

/**
 * Builds a validated concurrency limiter configuration that starts from [base] and changes what [configure] sets.
 *
 * @param base the configuration every property starts from; [ConcurrencyLimiterConfig.Default] by default.
 * @param configure changes what differs from [base].
 * @return the configuration.
 * @throws com.davils.kore.core.validation.report.ValidationException if a value is out of its bounds; the report
 *   names every problem.
 * @since 1.4.0
 */
public fun concurrencyLimiterConfig(
    base: ConcurrencyLimiterConfig = ConcurrencyLimiterConfig.Default,
    configure: ConcurrencyLimiterConfigBuilder.() -> Unit,
): ConcurrencyLimiterConfig {
    val builder = ConcurrencyLimiterConfigBuilder()
    builder.from(base)
    builder.configure()
    return builder.build()
}

/**
 * Creates a concurrency limiter: `concurrencyLimiter("api") { algorithm = aimdLimit() }`.
 *
 * @param name the name of the limiter, as [InstanceName] checks it.
 * @param environment the environment of the limiter; [Environment.Default] by default.
 * @param configure changes what differs from [ConcurrencyLimiterConfig.Default].
 * @return the limiter.
 * @throws IllegalArgumentException if [name] is no valid instance name.
 * @throws com.davils.kore.core.validation.report.ValidationException if the configuration is invalid.
 * @since 1.4.0
 */
public fun concurrencyLimiter(
    name: String,
    environment: Environment = Environment.Default,
    configure: ConcurrencyLimiterConfigBuilder.() -> Unit = {},
): ConcurrencyLimiter = ConcurrencyLimiter(
    InstanceName.of(name),
    concurrencyLimiterConfig(configure = configure),
    environment,
)

/**
 * Creates a concurrency limiter from a configuration built before.
 *
 * @param name the name of the limiter, as [InstanceName] checks it.
 * @param config the configuration.
 * @param environment the environment of the limiter; [Environment.Default] by default.
 * @return the limiter.
 * @throws IllegalArgumentException if [name] is no valid instance name.
 * @since 1.4.0
 */
public fun concurrencyLimiter(
    name: String,
    config: ConcurrencyLimiterConfig,
    environment: Environment = Environment.Default,
): ConcurrencyLimiter = ConcurrencyLimiter(InstanceName.of(name), config, environment)

/**
 * Returns a flow that collects this flow through [limiter] as a call of critical criticality: the whole collection
 * holds one permit, taken when it starts and ended when it ends.
 *
 * @receiver the flow to protect.
 * @param T the type of the elements.
 * @param limiter the limiter.
 * @return the protected flow, which ends with a [ConcurrencyLimitExceededException] if the limiter refuses the
 *   collection.
 * @since 1.4.0
 */
public fun <T> Flow<T>.concurrencyLimited(limiter: ConcurrencyLimiter): Flow<T> = through(limiter)
