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

package com.davils.kredis.patterns.lock

import com.davils.kore.core.outcome.Outcome
import com.davils.kredis.core.command.Commands
import com.davils.kredis.core.command.Value
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.patterns.internal.LockKeys
import com.davils.kredis.patterns.internal.LockScripts
import com.davils.kredis.patterns.internal.Lua
import com.davils.kredis.scripting.evaluate
import kotlin.time.ComparableTimeMark
import kotlin.time.Duration

/**
 * A lock held under an owner token of its own, drawn from secure randomness. Only the holder of the token can renew
 * or release the lock, so a holder whose lease ran out can never free the lock of the next holder. The [fence] grows
 * with every lease of the lock; a resource that remembers the highest fence it saw and refuses lower ones is safe
 * even from a holder that paused past its lease. Its `toString` shows neither the name, the fence nor the token.
 *
 * @property name the name of the lock.
 * @property fence the fencing token of the lease: higher than that of every earlier lease of the lock.
 * @property token the owner token, never shown.
 * @param keys the keys of the lock.
 * @param commands what runs the scripts.
 * @property leaseTime how long the lease lasts unless it is renewed.
 * @property acquired when the request that took the lock was sent; the watchdog counts the lease from here.
 * @since 1.0.0
 */
public class Lease internal constructor(
    public val name: String,
    public val fence: Long,
    internal val token: String,
    private val keys: LockKeys,
    private val commands: Commands,
    public val leaseTime: Duration,
    internal val acquired: ComparableTimeMark,
) {
    /**
     * Extends the lease to [leaseTime] from now, if this lease still holds the lock. The script is never tried again
     * once it may have reached the server.
     *
     * @return whether the lease still held the lock and was extended, or why Redis could not be asked.
     * @since 1.0.0
     */
    public suspend fun renew(): Outcome<Boolean, ClientFailure> = commands.evaluate(
        script = LockScripts.renew,
        keys = listOf(keys.lock),
        arguments = listOf(Value.of(token), Lua.millis(leaseTime)),
    )

    /**
     * Frees the lock, if this lease still holds it, and tells waiting callers through Pub/Sub.
     *
     * @return whether the lease still held the lock and freed it, or why Redis could not be asked.
     * @since 1.0.0
     */
    public suspend fun release(): Outcome<Boolean, ClientFailure> = commands.evaluate(
        script = LockScripts.release,
        keys = listOf(keys.lock),
        arguments = listOf(Value.of(token), Value(keys.channel.bytes)),
    )

    override fun toString(): String = "Lease(leaseTime=$leaseTime)"
}
