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

package com.davils.kredis.commands.list

import com.davils.kredis.core.command.Key
import com.davils.kredis.core.command.Value

/**
 * A value a blocking pop took from a list. Its `toString` shows neither the key nor the value.
 *
 * @property key the key of the list the value came from.
 * @property value the value.
 * @since 1.0.0
 */
public class Popped(public val key: Key, public val value: Value) {
    override fun equals(other: Any?): Boolean = other is Popped && other.key == key && other.value == value

    override fun hashCode(): Int = key.hashCode() * HASH_FACTOR + value.hashCode()

    override fun toString(): String = "Popped($key, $value)"

    private companion object {
        private const val HASH_FACTOR: Int = 31
    }
}
