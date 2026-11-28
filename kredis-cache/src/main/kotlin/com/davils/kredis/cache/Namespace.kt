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

import com.davils.kredis.cache.internal.Names
import com.davils.kredis.core.codec.Codec

/**
 * A namespace of a cache: a name and the codec of its values. Two namespaces of one name are the same namespace.
 *
 * @param T the type of the values.
 * @property name the name: 1 to [Limits.MAX_NAME_LENGTH] lower case letters, digits, dots, hyphens and underscores,
 *   starting with a letter or a digit.
 * @property codec the codec of the values, such as one of `Serialized`.
 * @since 1.0.0
 */
public class Namespace<T : Any> private constructor(public val name: String, public val codec: Codec<T>) {
    /**
     * The key of [id] in this namespace.
     *
     * @param id the identifier: 1 to [Limits.MAX_ID_LENGTH] characters of well-formed UTF-16 without control
     *   characters; text with an unpaired surrogate is refused, since it would share its key in Redis with another
     *   identifier.
     * @return the key, or `null` if [id] is no identifier.
     * @since 1.0.0
     */
    public fun keyOrNull(id: String): CacheKey<T>? = CacheKey(this, id).takeIf { Names.isId(id) }

    /**
     * The key of [id] in this namespace, as [keyOrNull] makes it.
     *
     * @param id the identifier.
     * @return the key.
     * @throws IllegalArgumentException if [id] is no identifier; the message never repeats it.
     * @since 1.0.0
     */
    public fun key(id: String): CacheKey<T> = requireNotNull(keyOrNull(id)) { "A key has 1 to 512 characters" }

    override fun equals(other: Any?): Boolean = other is Namespace<*> && other.name == name

    override fun hashCode(): Int = name.hashCode()

    override fun toString(): String = "Namespace($name)"

    /**
     * Making namespaces.
     *
     * @since 1.0.0
     */
    public companion object {
        private const val INVALID: String =
            "A namespace has 1 to 63 lower case letters, digits, dots, hyphens and underscores"

        /**
         * A namespace.
         *
         * @param T the type of the values.
         * @param name the name.
         * @param codec the codec of the values.
         * @return the namespace, or `null` if [name] is no name.
         * @since 1.0.0
         */
        public fun <T : Any> ofOrNull(name: String, codec: Codec<T>): Namespace<T>? =
            Namespace(name, codec).takeIf { Names.isName(name) }

        /**
         * A namespace, as [ofOrNull] makes it.
         *
         * @param T the type of the values.
         * @param name the name.
         * @param codec the codec of the values.
         * @return the namespace.
         * @throws IllegalArgumentException if [name] is no name; the message never repeats it.
         * @since 1.0.0
         */
        public fun <T : Any> of(name: String, codec: Codec<T>): Namespace<T> =
            requireNotNull(ofOrNull(name, codec)) { INVALID }
    }
}
