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

package com.davils.kredis.cache.internal

import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.map
import com.davils.kore.core.outcome.mapFailure
import com.davils.kredis.cache.CacheFailure
import com.davils.kredis.core.command.Commands
import com.davils.kredis.core.command.Key
import com.davils.kredis.core.failure.ClientFailure
import kotlinx.io.bytestring.ByteString
import kotlinx.io.bytestring.encodeToByteString
import kotlin.time.Duration

internal class RedisBackend(private val commands: Commands) : Backend {
    override val kind: String get() = KIND

    override suspend fun get(key: String): Outcome<ByteString?, CacheFailure> =
        commands.execute(RedisCommands.get(keyOf(key))).mapFailure(::unavailable)

    suspend fun getFromPrimary(key: String): Outcome<ByteString?, CacheFailure> =
        commands.execute(RedisCommands.getFromPrimary(keyOf(key))).mapFailure(::unavailable)

    override suspend fun put(key: String, value: ByteString, lifetime: Duration): Outcome<Unit, CacheFailure> =
        commands.execute(RedisCommands.set(keyOf(key), value, lifetime)).mapFailure(::unavailable)

    override suspend fun putAbsent(key: String, value: ByteString, lifetime: Duration): Outcome<Unit, CacheFailure> {
        val written = commands.execute(RedisCommands.setAbsent(keyOf(key), value, lifetime))
        return written.map { }.mapFailure(::unavailable)
    }

    override suspend fun delete(key: String): Outcome<Unit, CacheFailure> {
        val unlinked = commands.execute(RedisCommands.unlink(listOf(keyOf(key))))
        return unlinked.map { }.mapFailure(::unavailable)
    }

    override suspend fun deletePrefix(prefix: String): Outcome<Unit, CacheFailure> {
        val pattern = Patterns.startingWith(PREFIX + prefix)
        var cursor = RedisCommands.start
        var failure: CacheFailure?
        do {
            val scanned = commands.execute(RedisCommands.scan(cursor, pattern, BATCH.toLong()))
            when (scanned) {
                is Outcome.Success -> {
                    failure = unlinked(scanned.value.second.map(::Key))
                    cursor = scanned.value.first
                }

                is Outcome.Failure -> {
                    failure = unavailable(scanned.failure)
                }
            }
        } while (failure == null && !RedisCommands.isEnd(cursor))
        return failure?.let { found -> Outcome.Failure(found) } ?: DONE
    }

    fun keyOf(key: String): Key = Key((PREFIX + key).encodeToByteString())

    private suspend fun unlinked(keys: List<Key>): CacheFailure? {
        if (keys.isEmpty()) return null
        val outcome = commands.execute(RedisCommands.unlink(keys))
        val failure = (outcome as? Outcome.Failure)?.failure
        return failure?.let(::unavailable)
    }

    private fun unavailable(failure: ClientFailure): CacheFailure = CacheFailure.Unavailable(failure)

    companion object {
        const val PREFIX: String = "kredis:cache:"
        private const val KIND: String = "redis"
        private const val BATCH: Int = 500
        private val DONE: Outcome<Unit, CacheFailure> = Outcome.Success(Unit)
    }
}
