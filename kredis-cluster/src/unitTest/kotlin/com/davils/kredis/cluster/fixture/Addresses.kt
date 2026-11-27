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

package com.davils.kredis.cluster.fixture

import com.davils.konnect.core.port.Port
import com.davils.kredis.cluster.Slots
import com.davils.kredis.core.command.Key
import com.davils.kredis.core.endpoint.Host
import com.davils.kredis.core.endpoint.ServerAddress

internal const val HOST: String = "127.0.0.1"
internal const val LOW_KEY: String = "bar"
internal const val HIGH_KEY: String = "foo"
internal const val HALF: Int = 8192

private const val FIRST_PORT: Int = 7000
private const val SECOND_PORT: Int = 7001
private const val THIRD_PORT: Int = 7002
private const val REPLICA_PORT: Int = 7003

internal val A: ServerAddress = addressOf(FIRST_PORT)
internal val B: ServerAddress = addressOf(SECOND_PORT)
internal val C: ServerAddress = addressOf(THIRD_PORT)
internal val REPLICA: ServerAddress = addressOf(REPLICA_PORT)

internal val LOWER: IntRange = 0 until HALF
internal val UPPER: IntRange = HALF until Slots.COUNT

internal val HIGH_SLOT: Int = Slots.of(Key.of(HIGH_KEY))
internal val LOW_SLOT: Int = Slots.of(Key.of(LOW_KEY))

internal val HALVES: List<FakeShard> = listOf(FakeShard(LOWER, A, listOf(REPLICA)), FakeShard(UPPER, B))

internal fun addressOf(port: Int, host: String = HOST): ServerAddress = ServerAddress(Host.parse(host), Port(port))

internal fun idOf(address: ServerAddress): String = "node-${address.port.value}"
