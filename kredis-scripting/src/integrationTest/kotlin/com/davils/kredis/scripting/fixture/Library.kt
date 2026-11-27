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

import com.davils.kredis.scripting.FunctionLibrary

private const val PREFIX: String = "library"
private const val ENGINE: String = "LUA"

internal data class Library(val name: String = uniqueName(PREFIX)) {
    val echo: String = "${name}_echo"
    val read: String = "${name}_read"
    val shape: Shape = Shape(library = name, engine = ENGINE, functions = setOf(echo, read))
    val source: FunctionLibrary = FunctionLibrary(
        name = name,
        source = listOf(
            "#!lua name=$name",
            "redis.register_function('$echo', function(keys, args) return args[1] end)",
            "redis.register_function{",
            "    function_name = '$read',",
            "    callback = function(keys, args) return redis.call('GET', keys[1]) end,",
            "    flags = { 'no-writes' },",
            "}",
        ).joinToString(separator = "\n"),
    )
}
