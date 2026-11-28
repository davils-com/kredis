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
import com.davils.kore.core.outcome.failureOrNull
import com.davils.kredis.core.command.BlockingCommand
import com.davils.kredis.core.command.Command
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.reply.Reply
import com.davils.kredis.fixture.fake.FakeCommands
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldNotContain
import io.kotest.matchers.types.shouldBeInstanceOf

internal suspend fun <R> recorded(command: Command<R>, reply: Reply = OK): Recorded<R> {
    val fake = FakeCommands { reply }
    val result = fake.execute(command)
    val words = fake.commands.single().words
    return Recorded(words, result)
}

internal suspend fun <R> recorded(command: BlockingCommand<R>, reply: Reply = OK): Recorded<R> {
    val fake = FakeCommands { reply }
    val result = fake.block(command)
    val words = fake.commands.single().words
    return Recorded(words, result)
}

internal fun <R> success(value: R): Outcome<R, ClientFailure> = Outcome.Success(value)

internal fun Recorded<*>.shouldBeRefused() {
    result.failureOrNull().shouldBeInstanceOf<ClientFailure.Decode>()
}

internal infix fun <T : Any> T.shouldEqualOnly(same: T) {
    this shouldBe same
    hashCode() shouldBe same.hashCode()
    this shouldNotBe Any()
    toString() shouldNotContain HIDDEN
}

internal infix fun Any.shouldDifferFrom(others: List<Any>) {
    others.forEach { other -> this shouldNotBe other }
}
