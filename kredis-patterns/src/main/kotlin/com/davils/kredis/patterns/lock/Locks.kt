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

@file:OptIn(ExperimentalAtomicApi::class)

package com.davils.kredis.patterns.lock

import com.davils.kore.core.outcome.Outcome
import com.davils.kredis.core.command.Commands
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.patterns.ViolationCodes
import com.davils.kredis.patterns.internal.Contender
import com.davils.kredis.patterns.internal.Election
import com.davils.kredis.patterns.internal.KeyInput
import com.davils.kredis.patterns.internal.LockKeys
import com.davils.kredis.patterns.internal.ReleaseSignals
import com.davils.kredis.patterns.internal.Telemetry
import com.davils.kredis.patterns.internal.Watchdog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.time.Duration

/**
 * Distributed locks in Redis, each held by one owner at a time under a lease with a fencing token. A lock is taken
 * with `SET NX PX` under an owner token drawn from secure randomness, and only that owner renews or releases it, all
 * in Lua scripts that are never tried again once they may have reached the server. The fence of a lock grows with
 * every lease and never resets.
 *
 * [withLock] renews the lease through a watchdog while its block runs and cancels the block as soon as the lease is
 * lost: when Redis says another owner holds it, when the renewals failed for so long that the lease would run
 * out before the next one, or when no renewal was confirmed within the [LocksConfiguration.validity] of the
 * lease, counted from when the request that took or last renewed it was sent, even while a renewal is still
 * unanswered. [leader] runs a leader election on the same locks. Locks are safe to use from many
 * coroutines at once; they start no coroutine of their own outside the scope of the caller.
 *
 * @property configuration the configuration.
 * @param commands what runs the scripts, such as a client.
 * @param signals tells a waiting caller about releases.
 * @since 1.0.0
 */
public class Locks internal constructor(
    public val configuration: LocksConfiguration,
    private val commands: Commands,
    private val signals: ReleaseSignals,
) {
    internal val telemetry: Telemetry = Telemetry(
        pattern = Telemetry.LOCK,
        source = configuration.prefix,
        registry = configuration.meters,
        bus = configuration.events,
        logger = configuration.logger,
    )

    /**
     * Takes the lock [name], waiting up to [wait] for another owner to release it. A waiting caller asks again when
     * the lease of the holder ends, when it hears the lock released through Pub/Sub, and at least every retry
     * interval. The lease is not renewed; [Lease.renew] it or use [withLock].
     *
     * @param name the name of the lock, 1 to [com.davils.kredis.patterns.Limits.MAX_KEY_LENGTH] characters of
     *   well-formed text without braces.
     * @param wait how long to wait at most; zero, the default, asks once.
     * @return the lease, [LockFailure.Busy] when another owner held it all along, or [LockFailure.Failed] when Redis
     *   could not be asked or the name is invalid.
     * @since 1.0.0
     */
    public suspend fun acquire(name: String, wait: Duration = Duration.ZERO): Outcome<Lease, LockFailure> {
        val refusal = refusalOf(name)
        if (refusal != null) return Outcome.Failure(LockFailure.Failed(refusal))
        val attempt = contender(name).acquire(wait)
        telemetry.counted(attempt.outcome)
        return attempt.result
    }

    /**
     * Takes the lock [name], runs [block] under its lease and releases it afterwards, also when [block] fails or is
     * cancelled. While [block] runs, a watchdog renews the lease every renewal; when the lease is lost, [block] is
     * cancelled and the call answers [LockFailure.Lost]. What [block] throws is thrown on after the release.
     *
     * @param R the type of the value of the block.
     * @param name the name of the lock, 1 to [com.davils.kredis.patterns.Limits.MAX_KEY_LENGTH] characters of
     *   well-formed text without braces.
     * @param wait how long to wait at most for the lock; zero, the default, asks once.
     * @param block the work the lock guards; it gets the lease, whose fence it hands to the resources it changes.
     * @return the value of [block], or why it did not run or did not finish under the lock.
     * @since 1.0.0
     */
    public suspend fun <R> withLock(
        name: String,
        wait: Duration = Duration.ZERO,
        block: suspend (Lease) -> R,
    ): Outcome<R, LockFailure> = when (val acquired = acquire(name, wait)) {
        is Outcome.Success -> guarded(acquired.value, block)
        is Outcome.Failure -> acquired
    }

    /**
     * Enters the election of [name] and competes for its leadership for as long as [scope] lives. Every process that
     * competes names the same lock; the process that holds it leads, and its watchdog renews the lease. A process
     * that does not lead asks again after a backoff that grows with full jitter from the retry to the longest retry,
     * never waiting past the end of the lease of the leader and waking up early when it hears the lock released.
     * Cancelling [scope] resigns: a leader releases the lock and the leadership ends as [Leadership.Lost]; closing
     * the client ends the election too.
     *
     * @param name the name of the lock of the election, the same in every process that competes; as for [acquire].
     * @param scope the scope the election runs in.
     * @param options tunes the backoff of the election.
     * @return where the process stands in the election, starting as [Leadership.Following]; a
     *   [ClientFailure.Invalid] for an invalid name or invalid options.
     * @since 1.0.0
     */
    public fun leader(
        name: String,
        scope: CoroutineScope,
        options: ElectionOptionsBuilder.() -> Unit = {},
    ): Outcome<StateFlow<Leadership>, ClientFailure> {
        val builder = ElectionOptionsBuilder()
        builder.options()
        val refusal = refusalOf(name) ?: KeyInput.refusalOf(builder.validate())
        if (refusal != null) return Outcome.Failure(refusal)
        val state = MutableStateFlow<Leadership>(Leadership.Following)
        val election = Election(name = name, locks = this, options = builder.build(), state = state)
        scope.launch { election.run() }
        return Outcome.Success(state.asStateFlow())
    }

    override fun toString(): String = "Locks(${configuration.prefix})"

    internal fun contender(name: String): Contender = Contender(
        name = name,
        keys = LockKeys(configuration.prefix, name),
        commands = commands,
        configuration = configuration,
        signals = signals,
    )

    internal fun watchdog(lease: Lease): Watchdog = Watchdog(lease, configuration, telemetry)

    internal suspend fun released(name: String, timeout: Duration) {
        val channel = LockKeys(configuration.prefix, name).channel
        withTimeoutOrNull(timeout) { signals.released(channel).first() }
    }

    private fun refusalOf(name: String): ClientFailure? =
        KeyInput(key = name, code = ViolationCodes.INVALID_LOCK_NAME, isTag = true).refusal(SUBJECT)

    private suspend fun <R> guarded(lease: Lease, block: suspend (Lease) -> R): Outcome<R, LockFailure> =
        coroutineScope {
            val lost = AtomicBoolean(false)
            val work = async { block(lease) }
            val watchdog = launch {
                watchdog(lease).watch()
                lost.store(true)
                work.cancel()
            }
            try {
                work.join()
            } finally {
                watchdog.cancel()
                withContext(NonCancellable) { lease.release() }
            }
            outcomeOf(work, lost.load())
        }

    private suspend fun <R> outcomeOf(work: Deferred<R>, isLost: Boolean): Outcome<R, LockFailure> {
        if (work.isCancelled && isLost) return Outcome.Failure(LockFailure.Lost)
        return Outcome.Success(work.await())
    }

    private companion object {
        private const val SUBJECT: String = "lock"
    }
}
