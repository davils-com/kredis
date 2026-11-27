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

package com.davils.kredis.probabilistic.fixture

import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.failureOrNull
import com.davils.kore.core.outcome.getOrNull
import com.davils.kore.core.validation.violation.ViolationCode
import com.davils.kredis.core.command.Command
import com.davils.kredis.core.command.Key
import com.davils.kredis.core.command.Value
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.fixture.fake.FakeCommands
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.types.shouldBeInstanceOf

internal val KEY: Key = Key.of("k")

internal val OTHER: Key = Key.of("o")

internal val A: Value = Value.of("a")

internal val B: Value = Value.of("b")

internal suspend fun wordsOf(command: Command<*>): List<String> {
    val fake = FakeCommands()
    fake.execute(command)
    return fake.last?.words.orEmpty()
}

internal suspend fun wordsOf(outcome: Outcome<Command<*>, ClientFailure>): List<String> = wordsOf(outcome.built())

internal fun <R> Outcome<Command<R>, ClientFailure>.built(): Command<R> = getOrNull().shouldNotBeNull()

internal fun Outcome<*, ClientFailure>.codes(): List<ViolationCode> {
    val failure = failureOrNull().shouldBeInstanceOf<ClientFailure.Invalid>()
    return failure.report.violations.map { violation -> violation.code }
}

internal fun values(count: Int): List<Value> = List(count) { A }
