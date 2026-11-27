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

package com.davils.kredis.patterns.lock

/**
 * Where a process stands in a leader election of [Locks.leader].
 *
 * @since 1.0.0
 */
public sealed interface Leadership {
    /**
     * The process holds the lock of the election and leads. The watchdog renews the lease and the process stops
     * leading before the lease would run out unconfirmed; work that must never run twice passes [fencingToken] to
     * the resource it changes, which refuses tokens lower than the highest it saw.
     *
     * @property fencingToken the fence of the lease, higher than that of every earlier leader.
     * @since 1.0.0
     */
    public class Leading(public val fencingToken: Long) : Leadership {
        override fun equals(other: Any?): Boolean = other is Leading && other.fencingToken == fencingToken

        override fun hashCode(): Int = fencingToken.hashCode()

        override fun toString(): String = "Leading"
    }

    /**
     * Another process holds the lock; this one asks again after a backoff, or as soon as it hears the lock released.
     *
     * @since 1.0.0
     */
    public object Following : Leadership {
        override fun toString(): String = "Following"
    }

    /**
     * The process neither leads nor knows who does: its lease ran out or could not be renewed, Redis could not be
     * asked, or the election ended with its scope or its client. While the scope lives, it asks again after a
     * backoff.
     *
     * @since 1.0.0
     */
    public object Lost : Leadership {
        override fun toString(): String = "Lost"
    }
}
