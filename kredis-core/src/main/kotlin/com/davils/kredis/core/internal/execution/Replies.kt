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

package com.davils.kredis.core.internal.execution

import com.davils.kore.core.failure.contained
import com.davils.kore.core.outcome.Outcome
import com.davils.kredis.core.command.Command
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.internal.connection.Connection
import com.davils.kredis.core.internal.protocol.Frame
import com.davils.kredis.core.internal.telemetry.Diagnostics
import com.davils.kredis.core.reply.DecodeResult
import com.davils.kredis.core.reply.Reply

internal object Replies {
    suspend fun <R> single(
        connection: Connection,
        command: Command<R>,
        diagnostics: Diagnostics,
    ): Outcome<R, ClientFailure> {
        val reply = connection.single(Frame.of(command))
        return decoded(command, reply, diagnostics)
    }

    fun <R> decoded(
        command: Command<R>,
        reply: Outcome<Reply, ClientFailure>,
        diagnostics: Diagnostics,
    ): Outcome<R, ClientFailure> = when (reply) {
        is Outcome.Success -> decoded(command, reply.value, diagnostics)
        is Outcome.Failure -> reply
    }

    fun <R> decoded(command: Command<R>, reply: Reply, diagnostics: Diagnostics): Outcome<R, ClientFailure> {
        if (reply is Reply.Error) return Outcome.Failure(serverFailure(reply, diagnostics))
        val decoded = contained { command.decoder.decode(reply) }
        return decoded.fold(
            onSuccess = { result -> settled(command, result, diagnostics) },
            onFailure = { thrown -> failed(command, thrown.toString(), diagnostics) },
        )
    }

    private fun <R> settled(
        command: Command<R>,
        result: DecodeResult<R>,
        diagnostics: Diagnostics,
    ): Outcome<R, ClientFailure> = when (result) {
        is DecodeResult.Decoded -> Outcome.Success(result.value)
        is DecodeResult.Rejected -> failed(command, result.reason, diagnostics)
    }

    fun serverFailure(error: Reply.Error, diagnostics: Diagnostics): ClientFailure.Server =
        ClientFailure.Server(code = error.code, diagnostic = diagnostics.of(error.text), detail = error.text)

    private fun failed(command: Command<*>, reason: String, diagnostics: Diagnostics): Outcome<Nothing, ClientFailure> =
        Outcome.Failure(ClientFailure.Decode(command = command.label, diagnostic = diagnostics.of(reason)))
}
