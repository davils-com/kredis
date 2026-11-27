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

package com.davils.kredis.core.execution

import com.davils.kore.core.outcome.Outcome
import com.davils.kredis.core.command.Command
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.failure.Phase
import com.davils.kredis.core.internal.connection.Connection
import com.davils.kredis.core.internal.execution.Replies
import com.davils.kredis.core.internal.protocol.Frame
import com.davils.kredis.core.internal.telemetry.Diagnostics
import com.davils.kredis.core.reply.Reply
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration

internal class Scoped(val connection: Connection, private val timeout: Duration, val diagnostics: Diagnostics) {
    suspend fun <R> run(command: Command<R>, extra: Duration = Duration.ZERO): Outcome<R, ClientFailure> {
        val reply = exchanged(listOf(Frame.of(command)), extra).single()
        return Replies.decoded(command, reply, diagnostics)
    }

    suspend fun exchanged(frames: List<Frame>, extra: Duration = Duration.ZERO): List<Outcome<Reply, ClientFailure>> {
        val limit = timeout + extra
        return withTimeoutOrNull(limit) { connection.exchange(frames) }
            ?: List(frames.size) { Outcome.Failure(ClientFailure.Timeout(limit, Phase.Reply)) }
    }
}
