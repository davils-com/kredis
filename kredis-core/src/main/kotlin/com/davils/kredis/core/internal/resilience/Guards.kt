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

package com.davils.kredis.core.internal.resilience

import com.davils.kontinuity.bulkhead.Bulkhead
import com.davils.kontinuity.bulkhead.bulkhead
import com.davils.kontinuity.circuitbreaker.CircuitBreaker
import com.davils.kontinuity.circuitbreaker.CircuitBreakerConfig
import com.davils.kontinuity.circuitbreaker.circuitBreaker
import com.davils.kontinuity.circuitbreaker.circuitBreakerConfig
import com.davils.kontinuity.core.Environment
import com.davils.kontinuity.ratelimiter.RateLimiter
import com.davils.kontinuity.ratelimiter.rateLimiter
import com.davils.kontinuity.retry.Retry
import com.davils.kontinuity.retry.retry
import com.davils.kontinuity.retry.retryConfig
import com.davils.kontinuity.timelimiter.timeLimiter
import com.davils.kontinuity.timelimiter.timeLimiterConfig
import com.davils.kredis.core.ClientConfiguration
import com.davils.kredis.core.command.Safety
import com.davils.kredis.core.failure.FailureClass
import com.davils.kredis.core.failure.Phase

internal class Guards(configuration: ClientConfiguration, environment: Environment) {
    private val name = configuration.name

    private val resilience = configuration.resilience

    private val policy = RetryPolicy(resilience.isUncertainRetried)

    private val commandsName: String = name + COMMANDS

    private val retrying: Retry = retry(
        name = commandsName,
        config = retryConfig {
            maxAttempts = resilience.attempts
            backoff = resilience.backoff
            failures { ignoreIf { true } }
            results { failIf<Attempt.Failed> { attempt -> attempt.isRetryable } }
        },
        environment = environment,
    )

    val breaker: CircuitBreaker? = resilience.circuitBreaker?.let { base ->
        breakerOf(
            "$name$SERVER",
            base,
            environment,
        )
    }

    val connectBreaker: CircuitBreaker? =
        resilience.connectCircuitBreaker?.let { base -> breakerOf("$name$CONNECT", base, environment) }

    private val bulkhead: Bulkhead? = resilience.bulkhead?.let { config ->
        bulkhead(name = commandsName, config = config, environment = environment)
    }

    private val limiter: RateLimiter? = resilience.rateLimiter?.let { config ->
        rateLimiter(name = commandsName, config = config, environment = environment)
    }

    private val commandTimeout = configuration.connection.commandTimeout

    val commands: Guard = Guard(
        retrying = retrying,
        protections = listOfNotNull(limiter, bulkhead, breaker),
        limiter = timeLimiter(
            name = commandsName,
            config = timeLimiterConfig { timeout = commandTimeout },
            environment = environment,
        ),
        limit = commandTimeout,
        phase = Phase.Reply,
    )

    val connect: Guard = Guard(
        retrying = retry(
            name = "$name$CONNECT",
            config = retryConfig {
                maxAttempts = resilience.attempts
                backoff = resilience.backoff
                failures { ignoreIf { true } }
                results { failIf<Attempt.Failed> { attempt -> attempt.isRetryable } }
            },
            environment = environment,
        ),
        protections = listOfNotNull(connectBreaker),
        limiter = null,
        limit = null,
        phase = Phase.Connect,
    )

    val breakers: List<CircuitBreaker> = listOfNotNull(breaker, connectBreaker)

    fun retried(safety: Safety): Set<FailureClass> = policy.retried(safety)

    private fun breakerOf(instance: String, base: CircuitBreakerConfig, environment: Environment): CircuitBreaker =
        circuitBreaker(
            name = instance,
            config = circuitBreakerConfig(base) {
                failures { ignoreIf { true } }
                results { failIf<Attempt.Failed> { attempt -> attempt.isServerFault } }
            },
            environment = environment,
        )

    private companion object {
        private const val COMMANDS: String = ".commands"
        private const val CONNECT: String = ".connect"
        private const val SERVER: String = ".server"
    }
}
