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

package com.davils.kredis.fixture.fake

import com.davils.kore.core.outcome.Outcome
import com.davils.kredis.core.command.Argument
import com.davils.kredis.core.command.BlockingCommand
import com.davils.kredis.core.command.BlockingCommands
import com.davils.kredis.core.command.Command
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.reply.DecodeResult
import com.davils.kredis.core.reply.Reply
import kotlinx.io.bytestring.decodeToString
import java.util.concurrent.ConcurrentLinkedQueue

public class FakeCommands(
    private val responder: (RecordedCommand) -> Reply,
    private val failure: (RecordedCommand) -> ClientFailure?,
) : BlockingCommands {
    private val recorded = ConcurrentLinkedQueue<RecordedCommand>()

    public val commands: List<RecordedCommand> get() = recorded.toList()

    public val last: RecordedCommand? get() = recorded.lastOrNull()

    public constructor(responder: (RecordedCommand) -> Reply = { OK }) : this(responder = responder, failure = { null })

    override suspend fun <R> execute(command: Command<R>): Outcome<R, ClientFailure> {
        val entry = recordedOf(command)
        recorded += entry
        val failed = failure(entry) ?: return decoded(command, responder(entry))
        return Outcome.Failure(failed)
    }

    override suspend fun <R> block(command: BlockingCommand<R>): Outcome<R, ClientFailure> = execute(command.command)

    private fun <R> decoded(command: Command<R>, reply: Reply): Outcome<R, ClientFailure> {
        if (reply is Reply.Error) {
            return Outcome.Failure(ClientFailure.Server(code = reply.code, diagnostic = null, detail = reply.text))
        }
        return when (val result = command.decoder.decode(reply)) {
            is DecodeResult.Decoded -> {
                Outcome.Success(result.value)
            }

            is DecodeResult.Rejected -> {
                Outcome.Failure(
                    ClientFailure.Decode(command = command.label, diagnostic = result.reason),
                )
            }
        }
    }

    private fun recordedOf(command: Command<*>): RecordedCommand = RecordedCommand(
        name = command.name,
        subcommand = command.subcommand,
        arguments = command.arguments.map { argument -> argument.bytes.decodeToString() },
        keys = command.arguments.filterIsInstance<Argument.KeyArgument>().map { argument -> argument.key.text },
        bytes = command.arguments.map(Argument::bytes),
    )

    public companion object {
        public val OK: Reply = Reply.Status("OK")
    }
}
