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

package com.davils.kredis.patterns

import com.davils.kore.core.validation.violation.ViolationCode

/**
 * The stable codes of the violations the configurations and the calls of the patterns report.
 *
 * @since 1.0.0
 */
public object ViolationCodes {
    /**
     * A prefix of keys is empty, longer than [Limits.MAX_PREFIX_LENGTH], holds a brace, which would break the hash
     * tags of the keys, or is not well-formed UTF-16, such as text with an unpaired surrogate.
     *
     * @since 1.0.0
     */
    public val INVALID_PREFIX: ViolationCode = ViolationCode("kredis.patterns.invalid-prefix")

    /**
     * The name of a lock or an election is empty, longer than [Limits.MAX_KEY_LENGTH], holds a brace, which would put
     * the keys of the lock into different slots of a cluster, or is not well-formed UTF-16, such as text with an
     * unpaired surrogate, which would share its key with another name.
     *
     * @since 1.0.0
     */
    public val INVALID_LOCK_NAME: ViolationCode = ViolationCode("kredis.patterns.invalid-lock-name")

    /**
     * The key of an idempotent request or of a rate limit is empty, longer than [Limits.MAX_KEY_LENGTH] or not
     * well-formed UTF-16, such as text with an unpaired surrogate, which would share its key in Redis with another
     * key.
     *
     * @since 1.0.0
     */
    public val INVALID_KEY: ViolationCode = ViolationCode("kredis.patterns.invalid-key")

    /**
     * A lease is shorter than one millisecond or longer than [Limits.MAX_DURATION].
     *
     * @since 1.0.0
     */
    public val INVALID_LEASE_TIME: ViolationCode = ViolationCode("kredis.patterns.invalid-lease-time")

    /**
     * The renewal of a lease is shorter than one millisecond or not shorter than the validity of the lease, its lease
     * time less the margin for the drift of the clocks.
     *
     * @since 1.0.0
     */
    public val INVALID_RENEWAL: ViolationCode = ViolationCode("kredis.patterns.invalid-renewal")

    /**
     * The interval at which a waiting caller asks for a lock again is shorter than one millisecond or longer than
     * [Limits.MAX_DURATION].
     *
     * @since 1.0.0
     */
    public val INVALID_RETRY_INTERVAL: ViolationCode = ViolationCode("kredis.patterns.invalid-retry-interval")

    /**
     * The backoff of an election is not positive, longer than [Limits.MAX_DURATION] or its first pause is longer
     * than its longest.
     *
     * @since 1.0.0
     */
    public val INVALID_RETRY: ViolationCode = ViolationCode("kredis.patterns.invalid-retry")

    /**
     * The permits of a rate limit or of a request are below 1 or above their limit.
     *
     * @since 1.0.0
     */
    public val INVALID_PERMITS: ViolationCode = ViolationCode("kredis.patterns.invalid-permits")

    /**
     * The period of a rate limit is shorter than one millisecond or longer than [Limits.MAX_DURATION].
     *
     * @since 1.0.0
     */
    public val INVALID_PERIOD: ViolationCode = ViolationCode("kredis.patterns.invalid-period")

    /**
     * The retention of a completed request is shorter than one millisecond or longer than [Limits.MAX_DURATION].
     *
     * @since 1.0.0
     */
    public val INVALID_RETENTION: ViolationCode = ViolationCode("kredis.patterns.invalid-retention")

    /**
     * The name of a queue, a consumer group or a consumer is empty, longer than [Limits.MAX_NAME_LENGTH], holds
     * whitespace or is not well-formed UTF-16, or the name of a queue holds a brace, which would put its stream and
     * its dead letters into different slots of a cluster.
     *
     * @since 1.0.0
     */
    public val INVALID_NAME: ViolationCode = ViolationCode("kredis.patterns.invalid-name")

    /**
     * The batch of a queue is below 1 or above [Limits.MAX_BATCH_SIZE].
     *
     * @since 1.0.0
     */
    public val INVALID_BATCH_SIZE: ViolationCode = ViolationCode("kredis.patterns.invalid-batch-size")

    /**
     * The block timeout of a queue is shorter than one millisecond or longer than [Limits.MAX_DURATION].
     *
     * @since 1.0.0
     */
    public val INVALID_BLOCK_TIMEOUT: ViolationCode = ViolationCode("kredis.patterns.invalid-block-timeout")

    /**
     * The visibility timeout of a queue is not longer than its block timeout or longer than [Limits.MAX_DURATION].
     *
     * @since 1.0.0
     */
    public val INVALID_VISIBILITY_TIMEOUT: ViolationCode =
        ViolationCode("kredis.patterns.invalid-visibility-timeout")

    /**
     * The deliveries of an entry of a queue are below 1 or above [Limits.MAX_DELIVERIES].
     *
     * @since 1.0.0
     */
    public val INVALID_MAX_DELIVERIES: ViolationCode = ViolationCode("kredis.patterns.invalid-max-deliveries")

    /**
     * The length of a queue keeps no entry.
     *
     * @since 1.0.0
     */
    public val INVALID_MAX_LENGTH: ViolationCode = ViolationCode("kredis.patterns.invalid-max-length")

    /**
     * The backoff of a consumer never waits, so a server that fails would be asked without pause.
     *
     * @since 1.0.0
     */
    public val INVALID_BACKOFF: ViolationCode = ViolationCode("kredis.patterns.invalid-backoff")
}
