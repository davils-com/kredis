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

import com.davils.kore.core.outcome.Outcome
import com.davils.kredis.core.Client
import com.davils.kredis.core.command.BlockingCommand
import com.davils.kredis.core.command.Value
import com.davils.kredis.core.failure.ClientFailure
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.io.bytestring.decodeToString

internal fun <T> Outcome<T, ClientFailure>.value(): T = shouldBeInstanceOf<Outcome.Success<T>>().value

internal inline fun <reified F : ClientFailure> Outcome<*, ClientFailure>.failsWith(): F {
    val failure = (this as? Outcome.Failure)?.failure
    return failure.shouldBeInstanceOf<F>()
}

internal suspend fun <R> Client.blocked(command: BlockingCommand<R>): R {
    val outcome = exclusive { block(command) }
    return outcome.value().value()
}

internal fun textOf(value: Value?): String? = value?.run { bytes.decodeToString() }

internal fun valuesOf(vararg texts: String): List<Value> = texts.map(Value::of)
