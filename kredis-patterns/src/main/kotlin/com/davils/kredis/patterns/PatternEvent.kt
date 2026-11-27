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

import com.davils.konfetti.core.Event
import com.davils.konfetti.core.TopicKey
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.patterns.queue.DeadLetterReason

private const val HASH_FACTOR: Int = 31
private const val NONE: String = "none"

/**
 * What happened to a pattern that its caller cannot see in the result of a call, published on the bus of its
 * configuration under [TOPIC] while the topic has consumers. An event names the pattern by its [source], the prefix
 * of its keys or the name of its queue as the configuration set them, and never carries the name of a lock, a key, a
 * value or a token.
 *
 * @since 1.0.0
 */
public sealed interface PatternEvent : Event {
    /**
     * The prefix of the keys of the pattern, or the name of the queue.
     *
     * @since 1.0.0
     */
    public val source: String

    /**
     * A lease ran out or was taken over while it was held; the block it guarded was cancelled, or the leadership it
     * carried ended.
     *
     * @property source the prefix of the keys of the locks.
     * @since 1.0.0
     */
    public class LeaseLost(override val source: String) : PatternEvent {
        override fun equals(other: Any?): Boolean = other is LeaseLost && other.source == source

        override fun hashCode(): Int = source.hashCode()

        override fun toString(): String = "LeaseLost(source=$source)"
    }

    /**
     * A lease could not be renewed; it is tried again until the lease would run out.
     *
     * @property source the prefix of the keys of the locks.
     * @property failure why.
     * @since 1.0.0
     */
    public class RenewalFailed(override val source: String, public val failure: ClientFailure) : PatternEvent {
        override fun equals(other: Any?): Boolean =
            other is RenewalFailed && other.source == source && other.failure == failure

        override fun hashCode(): Int = source.hashCode() * HASH_FACTOR + failure.hashCode()

        override fun toString(): String = "RenewalFailed(source=$source, failure=$failure)"
    }

    /**
     * This process started or stopped leading an election.
     *
     * @property source the prefix of the keys of the locks.
     * @property isLeading whether it leads now.
     * @since 1.0.0
     */
    public class LeadershipChanged(override val source: String, public val isLeading: Boolean) : PatternEvent {
        override fun equals(other: Any?): Boolean =
            other is LeadershipChanged && other.source == source && other.isLeading == isLeading

        override fun hashCode(): Int = source.hashCode() * HASH_FACTOR + isLeading.hashCode()

        override fun toString(): String = "LeadershipChanged(source=$source, isLeading=$isLeading)"
    }

    /**
     * The result of an idempotent request was computed but could not be stored, so a repeated request computes it
     * again.
     *
     * @property source the prefix of the keys of the store.
     * @property failure why, or `null` when the claim had run out and another owner holds the request.
     * @since 1.0.0
     */
    public class ResultUnstored(override val source: String, public val failure: ClientFailure?) : PatternEvent {
        override fun equals(other: Any?): Boolean =
            other is ResultUnstored && other.source == source && other.failure == failure

        override fun hashCode(): Int = source.hashCode() * HASH_FACTOR + failure.hashCode()

        override fun toString(): String = "ResultUnstored(source=$source, failure=${failure ?: NONE})"
    }

    /**
     * A consumer of a queue failed to read and reads again after a backoff.
     *
     * @property source the name of the queue.
     * @property failure why.
     * @property attempt how many reads failed in a row.
     * @since 1.0.0
     */
    public class ConsumerInterrupted(
        override val source: String,
        public val failure: ClientFailure,
        public val attempt: Int,
    ) : PatternEvent {
        override fun equals(other: Any?): Boolean = other is ConsumerInterrupted &&
            other.source == source &&
            other.failure == failure &&
            other.attempt == attempt

        override fun hashCode(): Int = listOf(source, failure, attempt).hashCode()

        override fun toString(): String = "ConsumerInterrupted(source=$source, failure=$failure, attempt=$attempt)"
    }

    /**
     * An entry of a queue was moved to its dead letters.
     *
     * @property source the name of the queue.
     * @property reason why.
     * @since 1.0.0
     */
    public class DeadLettered(override val source: String, public val reason: DeadLetterReason) : PatternEvent {
        override fun equals(other: Any?): Boolean =
            other is DeadLettered && other.source == source && other.reason == reason

        override fun hashCode(): Int = source.hashCode() * HASH_FACTOR + reason.hashCode()

        override fun toString(): String = "DeadLettered(source=$source, reason=$reason)"
    }

    /**
     * The topic of the events of every pattern.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * The topic the events of every pattern are published under.
         *
         * @since 1.0.0
         */
        public val TOPIC: TopicKey<PatternEvent> = TopicKey("kredis.patterns")
    }
}
