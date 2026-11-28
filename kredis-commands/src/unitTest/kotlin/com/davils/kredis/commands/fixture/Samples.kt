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

package com.davils.kredis.commands.fixture

import com.davils.kredis.core.command.Key
import com.davils.kredis.core.command.Value

internal const val A: String = "a"
internal const val B: String = "b"
internal const val X: String = "x"
internal const val Y: String = "y"
internal const val ZERO: String = "0"
internal const val ONE: String = "1"
internal const val TWO: String = "2"
internal const val HIDDEN: String = "never-shown"

internal val KEY_A: Key = Key.of(A)
internal val KEY_B: Key = Key.of(B)
internal val VALUE_X: Value = Value.of(X)
internal val VALUE_Y: Value = Value.of(Y)
internal val SECRET_KEY: Key = Key.of(HIDDEN)
internal val SECRET_VALUE: Value = Value.of(HIDDEN)
