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
 * Builds a validated adaptive throttle configuration that starts from [base] and changes what [configure] sets.
 *
 * @param base the configuration every property starts from; [AdaptiveThrottleConfig.Default] by default.
 * @param configure changes what differs from [base].
 * @return the configuration.
 * @throws com.davils.kore.core.validation.report.ValidationException if a value is out of its bounds; the report
 *   names every problem.
 * @since 1.4.0
 */
public fun adaptiveThrottleConfig(
    base: AdaptiveThrottleConfig = AdaptiveThrottleConfig.Default,
    configure: AdaptiveThrottleConfigBuilder.() -> Unit,
): AdaptiveThrottleConfig {
    val builder = AdaptiveThrottleConfigBuilder()
    builder.from(base)
    builder.configure()
    return builder.build()
}

/**
 * Creates an adaptive throttle: `adaptiveThrottle("payments") { multiplier = 2.0 }`.
 *
 * @param name the name of the throttle, as [InstanceName] checks it.
 * @param environment the environment of the throttle; [Environment.Default] by default.
 * @param configure changes what differs from [AdaptiveThrottleConfig.Default].
 * @return the throttle.
 * @throws IllegalArgumentException if [name] is no valid instance name.
 * @throws com.davils.kore.core.validation.report.ValidationException if the configuration is invalid.
 * @since 1.4.0
 */
public fun adaptiveThrottle(
    name: String,
    environment: Environment = Environment.Default,
    configure: AdaptiveThrottleConfigBuilder.() -> Unit = {},
): AdaptiveThrottle = AdaptiveThrottle(
    InstanceName.of(name),
    adaptiveThrottleConfig(configure = configure),
    environment,
)

/**
 * Creates an adaptive throttle from a configuration built before.
 *
 * @param name the name of the throttle, as [InstanceName] checks it.
 * @param config the configuration.
 * @param environment the environment of the throttle; [Environment.Default] by default.
 * @return the throttle.
 * @throws IllegalArgumentException if [name] is no valid instance name.
 * @since 1.4.0
 */
public fun adaptiveThrottle(
    name: String,
    config: AdaptiveThrottleConfig,
    environment: Environment = Environment.Default,
): AdaptiveThrottle = AdaptiveThrottle(InstanceName.of(name), config, environment)

/**
 * Returns a flow that collects this flow through [throttle] as a call of critical criticality: the throttle decides
 * once, when the collection starts, and counts how it ended.
 *
 * @receiver the flow to protect.
 * @param T the type of the elements.
 * @param throttle the throttle.
 * @return the protected flow, which ends with a [ThrottledException] if the throttle rejects the collection.
 * @since 1.4.0
 */
public fun <T> Flow<T>.throttled(throttle: AdaptiveThrottle): Flow<T> = through(throttle)
