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

import com.davils.kore.core.outcome.Outcome
import com.davils.kredis.core.command.Command
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.failure.ErrorCode
import com.davils.kredis.fixture.fake.FakeCommands
import kotlinx.io.bytestring.decodeToString

internal val Command<*>.texts: List<String> get() = words.map { word -> word.decodeToString() }

internal val FakeCommands.sent: List<List<String>> get() = commands.map { command -> command.words }

internal val FakeCommands.names: List<String> get() = commands.map { command -> command.name }

internal fun <T> succeeded(value: T): Outcome<T, ClientFailure> = Outcome.Success(value)

internal fun failedWith(text: String): Outcome<Nothing, ClientFailure> =
    Outcome.Failure(ClientFailure.Server(code = ErrorCode.of(text), detail = text))
