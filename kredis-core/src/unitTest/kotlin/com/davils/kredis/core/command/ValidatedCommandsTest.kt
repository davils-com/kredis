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

@file:OptIn(DavilsInternal::class, ExperimentalCoroutinesApi::class)

package com.davils.kredis.core.command

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.outcome.Outcome
import com.davils.kredis.core.ViolationCodes
import com.davils.kredis.core.command.fixture.Count
import com.davils.kredis.core.command.fixture.CountBuilder
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.fixture.ScriptedServer
import com.davils.kredis.core.fixture.ScriptedTransport
import com.davils.kredis.core.fixture.clientOf
import com.davils.kredis.core.fixture.failsWith
import com.davils.kredis.core.fixture.integer
import com.davils.kredis.core.reply.Decoders
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.ExperimentalCoroutinesApi

private const val SUBJECT: String = "count"
private const val INCRBY: String = "INCRBY"

private fun incrementOf(count: Count): Command<Long> = command(INCRBY, Decoders.integer) {
    key(Key.of("counter"))
    number(count.value)
}

class ValidatedCommandsTest : FunSpec({
    context("a command that was validated when it was built").config(coroutineTestScope = true) {
        test("runs once it was built and sends nothing when it could not be") {
            val server = ScriptedServer { command -> listOf(integer(1)).takeIf { command.first() == INCRBY } }
            val client = clientOf(ScriptedTransport(server))
            val built = checked(SUBJECT, Count(1), ::incrementOf)
            client.execute(built) shouldBe Outcome.Success(1L)
            val refused = checked(SUBJECT, Count(-1), ::incrementOf)
            client.execute(refused) shouldBe refused
            server.names.count { name -> name == INCRBY } shouldBe 1
        }
    }

    context("checking the input of a command") {
        test("builds the command from valid input and reports every violation of invalid input") {
            checked(SUBJECT, Count(2), ::incrementOf).getOrNullLabel() shouldBe INCRBY
            val refused = checked(SUBJECT, Count(-1), ::incrementOf)
            val invalid = (refused as Outcome.Failure).failure as ClientFailure.Invalid
            invalid.report.subject shouldBe SUBJECT
            invalid.report.errors.map { violation -> violation.code } shouldBe listOf(ViolationCodes.INVALID_ARGUMENT)
        }

        test("builds the command from a builder whose description is valid") {
            val valid = CountBuilder()
            valid.value = 1
            valid.commandOf(::incrementOf).getOrNullLabel() shouldBe INCRBY
            val invalid = CountBuilder()
            invalid.value = -1
            invalid.commandOf(::incrementOf).failsWith<ClientFailure.Invalid>()
        }
    }
})

private fun Outcome<Command<*>, ClientFailure>.getOrNullLabel(): String? {
    val built = this as? Outcome.Success ?: return null
    return built.value.label
}
