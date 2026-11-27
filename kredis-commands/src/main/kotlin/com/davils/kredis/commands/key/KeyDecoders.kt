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

package com.davils.kredis.commands.key

import com.davils.kredis.core.reply.Decoder
import com.davils.kredis.core.reply.Decoders
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant

internal object KeyDecoders {
    private const val MISSING: Long = -2
    private const val PERSISTENT: Long = -1

    private val types: Map<String, KeyType> = mapOf(
        "none" to KeyType.None,
        "string" to KeyType.String,
        "list" to KeyType.List,
        "set" to KeyType.Set,
        "zset" to KeyType.SortedSet,
        "hash" to KeyType.Hash,
        "stream" to KeyType.Stream,
    )

    val timeToLive: Decoder<TimeToLive> = Decoders.mapped(Decoders.integer, ::timeToLiveOf)

    val timesToLive: Decoder<List<TimeToLive>> = Decoders.list(timeToLive)

    val expireTime: Decoder<ExpireTime> = Decoders.mapped(Decoders.integer, ::expireTimeOf)

    val type: Decoder<KeyType> = Decoders.mapped(Decoders.status) { name -> types[name] ?: KeyType.Other }

    private fun timeToLiveOf(milliseconds: Long): TimeToLive = TimeToLive.Missing.takeIf { milliseconds == MISSING }
        ?: TimeToLive.Persistent.takeIf { milliseconds == PERSISTENT }
        ?: TimeToLive.Expiring(milliseconds.milliseconds)

    private fun expireTimeOf(milliseconds: Long): ExpireTime = ExpireTime.Missing.takeIf { milliseconds == MISSING }
        ?: ExpireTime.Persistent.takeIf { milliseconds == PERSISTENT }
        ?: ExpireTime.At(Instant.fromEpochMilliseconds(milliseconds))
}
