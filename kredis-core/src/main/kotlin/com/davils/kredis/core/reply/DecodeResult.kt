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

package com.davils.kredis.core.reply

/**
 * What a decoder made of a reply.
 *
 * @since 1.0.0
 */
public sealed interface DecodeResult<out T> {
    /**
     * The reply had the expected shape.
     *
     * @param T the type of the decoded value.
     * @property value the decoded value.
     * @since 1.0.0
     */
    public class Decoded<out T>(public val value: T) : DecodeResult<T> {
        override fun equals(other: Any?): Boolean = other is Decoded<*> && other.value == value

        override fun hashCode(): Int = value.hashCode()

        override fun toString(): String = "Decoded"
    }

    /**
     * The reply had another shape.
     *
     * @property reason what was expected and what came, without the content of the reply.
     * @since 1.0.0
     */
    public class Rejected(public val reason: String) : DecodeResult<Nothing> {
        override fun equals(other: Any?): Boolean = other is Rejected && other.reason == reason

        override fun hashCode(): Int = reason.hashCode()

        override fun toString(): String = "Rejected($reason)"
    }
}
