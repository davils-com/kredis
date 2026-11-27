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

package com.davils.kredis.patterns.lock.fixture

import com.davils.kredis.core.command.Key
import com.davils.kredis.core.reply.Reply
import com.davils.kredis.fixture.fake.RecordedCommand
import com.davils.kredis.patterns.fixture.Scripted
import com.davils.kredis.patterns.fixture.argv
import com.davils.kredis.patterns.fixture.integers
import com.davils.kredis.patterns.internal.LockScripts
import com.davils.kredis.patterns.lock.Locks
import com.davils.kredis.patterns.lock.LocksBuilder
import kotlin.time.ComparableTimeMark
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource

class LockStore(private val timeSource: TimeSource.WithComparableMarks) {
    private val holders = mutableMapOf<String, Pair<String, ComparableTimeMark?>>()

    private val fences = mutableMapOf<String, Long>()

    val scripted: Scripted = Scripted()

    val signals: Signals = Signals()

    var acquisitions: Reply? = null

    var renewals: Reply? = null

    var releases: Reply? = null

    suspend fun installed(): LockStore {
        scripted.on(LockScripts.acquire) { command -> acquisitions ?: acquired(command) }
        scripted.on(LockScripts.renew) { command -> renewals ?: renewed(command) }
        scripted.on(LockScripts.release) { command -> releases ?: released(command) }
        return this
    }

    fun locks(configure: LocksBuilder.() -> Unit = {}): Locks {
        val builder = LocksBuilder()
        builder.timeSource = timeSource
        builder.configure()
        return Locks(configuration = builder.build(), commands = scripted.commands, signals = signals)
    }

    fun holder(name: String): String? = holders[keyOf(name)]?.takeIf { hold -> isAlive(hold) }?.first

    fun hold(name: String, ttl: Duration) {
        holders[keyOf(name)] = THIEF to timeSource.markNow() + ttl
    }

    fun holdForever(name: String) {
        holders[keyOf(name)] = THIEF to null
    }

    fun free(name: String) {
        holders.remove(keyOf(name))
    }

    private fun acquired(command: RecordedCommand): Reply {
        val (key, fence) = command.keys
        val (token, lease) = command.argv
        val current = holders[key]?.takeIf(::isAlive)
            ?: return granted(key = key, fence = fence, token = token, lease = lease)
        val ttl = current.second?.let { expiry -> -expiry.elapsedNow() }
        return integers(0, ttl?.inWholeMilliseconds ?: NO_EXPIRY)
    }

    private fun granted(key: String, fence: String, token: String, lease: String): Reply {
        holders[key] = token to timeSource.markNow() + lease.toLong().milliseconds
        val next = (fences[fence] ?: 0) + 1
        fences[fence] = next
        return integers(1, next)
    }

    private fun renewed(command: RecordedCommand): Reply {
        val key = command.keys.single()
        val (token, lease) = command.argv
        val isOwner = holders[key]?.takeIf(::isAlive)?.first == token
        if (isOwner) holders[key] = token to timeSource.markNow() + lease.toLong().milliseconds
        return Reply.Integer(1L.takeIf { isOwner } ?: 0L)
    }

    private fun released(command: RecordedCommand): Reply {
        val key = command.keys.single()
        val (token, channel) = command.argv
        val isOwner = holders[key]?.takeIf(::isAlive)?.first == token
        if (isOwner) holders.remove(key)
        if (isOwner) signals.release(Key.of(channel))
        return Reply.Integer(1L.takeIf { isOwner } ?: 0L)
    }

    private fun isAlive(hold: Pair<String, ComparableTimeMark?>): Boolean = hold.second?.hasNotPassedNow() != false

    companion object {
        const val PREFIX: String = "kredis:lock:"
        const val THIEF: String = "thief"

        private const val NO_EXPIRY: Long = -1

        fun keyOf(name: String): String = "$PREFIX{$name}"

        fun channelOf(name: String): Key = Key.of("$PREFIX{$name}:released")
    }
}
