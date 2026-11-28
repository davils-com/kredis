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

@file:OptIn(DavilsInternal::class)

package com.davils.kredis.scripting

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableList
import com.davils.kore.core.text.SafeText

/**
 * A library of functions as `FUNCTION LIST` describes it. Its `toString` shows only the engine, escaped through
 * `SafeText` because the server names it, and the number of functions.
 *
 * @property library the name of the library.
 * @property engine the engine, such as `LUA`.
 * @param functions the names of its functions.
 * @since 1.0.0
 */
public class FunctionInfo(public val library: String, public val engine: String, functions: List<String>) {
    /**
     * The names of its functions, in the order the server listed them.
     *
     * @since 1.0.0
     */
    public val functions: List<String> = functions.immutableList()

    override fun equals(other: Any?): Boolean =
        other is FunctionInfo && other.library == library && other.engine == engine && other.functions == functions

    override fun hashCode(): Int = listOf(library, engine, functions).hashCode()

    override fun toString(): String = "FunctionInfo(engine=${SafeText.text(engine)}, ${functions.size} functions)"
}
