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

package com.davils.kredis.cache

import com.davils.kredis.core.failure.ClientFailure
import kotlin.time.Duration

/**
 * Why a call of a cache failed. No failure carries a key, an identifier or a value.
 *
 * @since 1.0.0
 */
public sealed interface CacheFailure {
    /**
     * A constant sentence that names the failure.
     *
     * @since 1.0.0
     */
    public val message: String

    /**
     * The backend did not answer.
     *
     * @property cause the failure of the client.
     * @since 1.0.0
     */
    public class Unavailable(public val cause: ClientFailure) : CacheFailure {
        override val message: String get() = "The backend of the cache did not answer"

        override fun equals(other: Any?): Boolean = other is Unavailable && other.cause == cause

        override fun hashCode(): Int = cause.hashCode()

        override fun toString(): String = "Unavailable($cause)"
    }

    /**
     * The stored bytes do not decode to the type of the namespace, or its codec threw while it decoded them; the
     * entry is treated as missing by `getOrLoad`.
     *
     * @since 1.0.0
     */
    public object Corrupt : CacheFailure {
        override val message: String get() = "The cached value does not match the type of its namespace"

        override fun toString(): String = "Corrupt"
    }

    /**
     * The codec of the namespace threw while it encoded a value; nothing was written. It is a fault of the codec, not
     * of the backend, so it does not count against the health of the cache.
     *
     * @since 1.0.0
     */
    public object Unencodable : CacheFailure {
        override val message: String get() = "The codec of the namespace cannot encode the value"

        override fun toString(): String = "Unencodable"
    }

    /**
     * A lifetime is not positive or not finite; nothing was written.
     *
     * @property lifetime the lifetime.
     * @since 1.0.0
     */
    public class InvalidLifetime(public val lifetime: Duration) : CacheFailure {
        override val message: String get() = "A cached value lives for a positive and finite time"

        override fun equals(other: Any?): Boolean = other is InvalidLifetime && other.lifetime == lifetime

        override fun hashCode(): Int = lifetime.hashCode()

        override fun toString(): String = "InvalidLifetime($lifetime)"
    }
}
