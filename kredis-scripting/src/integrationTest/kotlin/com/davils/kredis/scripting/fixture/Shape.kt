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

package com.davils.kredis.scripting.fixture

import com.davils.kredis.scripting.FunctionInfo

internal data class Shape(val library: String, val engine: String, val functions: Set<String>) {
    companion object {
        fun of(infos: List<FunctionInfo>): List<Shape> = infos.map { info ->
            Shape(library = info.library, engine = info.engine, functions = info.functions.toSet())
        }
    }
}
