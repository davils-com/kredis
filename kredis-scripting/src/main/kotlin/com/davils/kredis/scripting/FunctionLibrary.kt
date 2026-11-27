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

package com.davils.kredis.scripting

/**
 * A library of Redis functions: its name and its source, which starts with the shebang line that names the engine
 * and the library, such as `#!lua name=mylib`. Its `toString` shows neither the name nor the source.
 *
 * @property name the name of the library, as its shebang line declares it.
 * @property source the source.
 * @since 1.0.0
 */
public class FunctionLibrary(public val name: String, public val source: String) {
    override fun equals(other: Any?): Boolean = other is FunctionLibrary && other.name == name && other.source == source

    override fun hashCode(): Int = name.hashCode() * HASH_FACTOR + source.hashCode()

    override fun toString(): String = "FunctionLibrary(${source.length} characters)"

    private companion object {
        private const val HASH_FACTOR: Int = 31
    }
}
