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

@file:OptIn(DavilsInternal::class)

package com.davils.kredis.core.internal.execution

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.flatMap
import com.davils.kore.core.outcome.onFailure
import com.davils.kredis.core.command.Command
import com.davils.kredis.core.command.Safety
import com.davils.kredis.core.command.command
import com.davils.kredis.core.execution.Pipeline
import com.davils.kredis.core.execution.Queued
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.internal.connection.Connection
import com.davils.kredis.core.internal.connection.ConnectionFan
import com.davils.kredis.core.internal.protocol.Frame
import com.davils.kredis.core.internal.replica.Router
import com.davils.kredis.core.internal.resilience.Guards
import com.davils.kredis.core.internal.telemetry.Diagnostics
import com.davils.kredis.core.internal.telemetry.Telemetry
import com.davils.kredis.core.reply.Decoders
import com.davils.kredis.core.reply.Reply

internal class Shared(
    private val router: Router,
    private val primary: ConnectionFan,
    private val guards: Guards,
    private val telemetry: Telemetry,
    private val diagnostics: Diagnostics,
) {
    private suspend fun <R> routed(
        safety: Safety,
        block: suspend (Connection) -> Outcome<R, ClientFailure>,
    ): Outcome<R, ClientFailure> = when (val connection = router.connection(safety)) {
        is Outcome.Success -> block(connection.value)
        is Outcome.Failure -> connection
    }

    suspend fun <R> single(command: Command<R>): Outcome<R, ClientFailure> = telemetry.traced(command.label) {
        guards.commands.run(guards.retried(command.safety)) {
            routed(command.safety) { connection -> Replies.single(connection, command, diagnostics) }
        }
    }

    suspend fun <R> asking(command: Command<R>): Outcome<R, ClientFailure> = telemetry.traced(command.label) {
        guards.commands.run(guards.retried(command.safety)) {
            primary.next().flatMap { connection -> askedOn(connection, command) }
        }
    }

    private suspend fun <R> askedOn(connection: Connection, command: Command<R>): Outcome<R, ClientFailure> {
        val replies = connection.exchange(listOf(Frame.of(ASKING), Frame.of(command)))
        val asked = Replies.decoded(ASKING, replies.first(), diagnostics)
        return asked.flatMap { Replies.decoded(command, replies.last(), diagnostics) }
    }

    suspend fun pipelined(pipeline: Pipeline): Outcome<Unit, ClientFailure> {
        val queued = pipeline.queued
        val refusal = Refusals.ofBatch(queued.map(Queued<*>::command))
        if (refusal != null) {
            queued.forEach { entry -> entry.failWith(refusal) }
            return Outcome.Failure(refusal)
        }
        return Outcome.Success(Unit).takeIf { queued.isEmpty() } ?: sent(pipeline)
    }

    private suspend fun sent(pipeline: Pipeline): Outcome<Unit, ClientFailure> {
        val queued = pipeline.queued
        val sent = telemetry.traced(PIPELINE, queued.size) {
            guards.commands.run(guards.retried(pipeline.safety)) {
                routed(pipeline.safety) { connection -> batch(connection, queued) }
            }
        }
        return sent.onFailure { failure -> queued.forEach { entry -> entry.failWith(failure) } }
    }

    private suspend fun batch(connection: Connection, queued: List<Queued<*>>): Outcome<Unit, ClientFailure> {
        val replies = connection.exchange(queued.map { entry -> Frame.of(entry.command) })
        val broken = replies.firstNotNullOfOrNull { reply -> (reply as? Outcome.Failure)?.failure }
        if (broken != null) return Outcome.Failure(broken)
        queued.zip(replies).forEach { (entry, reply) -> entry.settledBy(reply) }
        return Outcome.Success(Unit)
    }

    private fun <R> Queued<R>.settledBy(reply: Outcome<Reply, ClientFailure>) {
        settle(Replies.decoded(command, reply, diagnostics))
    }

    private companion object {
        private const val PIPELINE: String = "PIPELINE"

        private val ASKING: Command<Unit> = command("ASKING", Decoders.ok, Safety.Idempotent)
    }
}
