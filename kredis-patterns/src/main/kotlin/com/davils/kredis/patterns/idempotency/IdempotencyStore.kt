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

package com.davils.kredis.patterns.idempotency

import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.map
import com.davils.kredis.core.command.Commands
import com.davils.kredis.core.command.Key
import com.davils.kredis.core.command.Value
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.patterns.PatternEvent
import com.davils.kredis.patterns.ViolationCodes
import com.davils.kredis.patterns.internal.ClaimCode
import com.davils.kredis.patterns.internal.ClaimReply
import com.davils.kredis.patterns.internal.IdempotencyScripts
import com.davils.kredis.patterns.internal.KeyInput
import com.davils.kredis.patterns.internal.Lua
import com.davils.kredis.patterns.internal.Outcomes
import com.davils.kredis.patterns.internal.Telemetry
import com.davils.kredis.patterns.internal.Tokens
import com.davils.kredis.scripting.evaluate
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/**
 * A store that runs every request at most once at a time and replays its result: a caller claims the key of a
 * request under an owner token drawn from secure randomness, and only that owner completes or abandons it, all in
 * Lua scripts that are never tried again once they may have reached the server. A claim runs out after the lease of
 * the store, so a crashed owner frees its request; a completed request is replayed for the retention of the store. A
 * store is safe to use from many coroutines at once.
 *
 * The keys of a store are its prefix and the key of a request, nothing else: two stores on one prefix, in one process
 * or in many, are one store and share every claim and every result, whatever their lease and retention. That is how
 * the processes of one service share their requests; give stores whose requests must stay apart prefixes of their
 * own.
 *
 * @property configuration the configuration.
 * @param commands what runs the scripts, such as a client.
 * @since 1.0.0
 */
public class IdempotencyStore internal constructor(
    public val configuration: IdempotencyConfiguration,
    private val commands: Commands,
) {
    private val telemetry = Telemetry(
        pattern = Telemetry.IDEMPOTENCY,
        source = configuration.prefix,
        registry = configuration.meters,
        bus = configuration.events,
        logger = configuration.logger,
    )

    /**
     * Claims the request [key], unless another caller holds or completed it.
     *
     * @param key the key of the request, such as the idempotency key a client sent, 1 to
     *   [com.davils.kredis.patterns.Limits.MAX_KEY_LENGTH] characters of well-formed text.
     * @return the claim, or why Redis could not be asked; a [ClientFailure.Invalid] for an invalid key, before
     *   anything is sent.
     * @since 1.0.0
     */
    public suspend fun claim(key: String): Outcome<Claim, ClientFailure> {
        val refusal = KeyInput(key, ViolationCodes.INVALID_KEY).refusal(SUBJECT)
        if (refusal != null) return Outcome.Failure(refusal)
        val ticket = Ticket(key, Tokens.next())
        val claimed = commands.evaluate(
            script = IdempotencyScripts.claim,
            keys = listOf(keyOf(key)),
            arguments = listOf(Value.of(ticket.token), Lua.millis(configuration.lease)),
        )
        val claim = claimed.map { reply -> claimOf(ticket, reply) }
        telemetry.counted(outcomeOf(claim))
        return claim
    }

    /**
     * Stores [value] as the result of the request of [ticket], if the ticket still holds it, and keeps it for the
     * retention of the store.
     *
     * @param ticket the claim.
     * @param value the result.
     * @return whether the ticket still held the request and the result was stored, or why Redis could not be asked.
     * @since 1.0.0
     */
    public suspend fun complete(ticket: Ticket, value: Value): Outcome<Boolean, ClientFailure> = commands.evaluate(
        script = IdempotencyScripts.complete,
        keys = listOf(keyOf(ticket.key)),
        arguments = listOf(Value.of(ticket.token), value, Lua.millis(configuration.retention)),
    )

    /**
     * Gives the request of [ticket] up, if the ticket still holds it and it is not completed, so another caller may
     * claim it at once.
     *
     * @param ticket the claim.
     * @return whether the request was given up, or why Redis could not be asked.
     * @since 1.0.0
     */
    public suspend fun abandon(ticket: Ticket): Outcome<Boolean, ClientFailure> = commands.evaluate(
        script = IdempotencyScripts.abandon,
        keys = listOf(keyOf(ticket.key)),
        arguments = listOf(Value.of(ticket.token)),
    )

    /**
     * Runs [block] for the request [key] unless it ran before or runs elsewhere. A new request is claimed, its block
     * runs and its result is stored; when the result cannot be stored, the claim is abandoned so the request can run
     * again, and a [PatternEvent.ResultUnstored] tells about it. When [block] throws, the claim is abandoned and the
     * exception is thrown on.
     *
     * @param key the key of the request, 1 to [com.davils.kredis.patterns.Limits.MAX_KEY_LENGTH] characters.
     * @param block computes the result of a new request.
     * @return what was done, or why Redis could not be asked for the claim.
     * @since 1.0.0
     */
    public suspend fun once(key: String, block: suspend () -> Value): Outcome<OnceResult, ClientFailure> =
        when (val claimed = claim(key)) {
            is Outcome.Success -> Outcome.Success(resultOf(claimed.value, block))
            is Outcome.Failure -> claimed
        }

    override fun toString(): String = "IdempotencyStore(${configuration.prefix})"

    private suspend fun resultOf(claim: Claim, block: suspend () -> Value): OnceResult = when (claim) {
        is Claim.Claimed -> computed(claim.ticket, block)
        is Claim.Completed -> OnceResult.Replayed(claim.value)
        Claim.InProgress -> OnceResult.InProgress
    }

    private suspend fun computed(ticket: Ticket, block: suspend () -> Value): OnceResult {
        var isStored = false
        try {
            val value = block()
            isStored = isStored(complete(ticket, value))
            return OnceResult.Computed(value)
        } finally {
            if (!isStored) withContext(NonCancellable) { abandon(ticket) }
        }
    }

    private fun isStored(stored: Outcome<Boolean, ClientFailure>): Boolean {
        val failure = (stored as? Outcome.Failure)?.failure
        val isStored = (stored as? Outcome.Success)?.value == true
        if (!isStored) telemetry.emit { PatternEvent.ResultUnstored(telemetry.source, failure) }
        return isStored
    }

    private fun claimOf(ticket: Ticket, reply: ClaimReply): Claim = when (reply.code) {
        ClaimCode.Claimed -> Claim.Claimed(ticket)
        ClaimCode.InProgress -> Claim.InProgress
        ClaimCode.Completed -> Claim.Completed(reply.value)
    }

    private fun outcomeOf(claim: Outcome<Claim, ClientFailure>): String = when (claim) {
        is Outcome.Failure -> {
            Outcomes.FAILED
        }

        is Outcome.Success -> {
            when (claim.value) {
                is Claim.Claimed -> Outcomes.CLAIMED
                Claim.InProgress -> Outcomes.IN_PROGRESS
                is Claim.Completed -> Outcomes.COMPLETED
            }
        }
    }

    private fun keyOf(key: String): Key = Key.of("${configuration.prefix}$key")

    private companion object {
        private const val SUBJECT: String = "idempotent request"
    }
}
