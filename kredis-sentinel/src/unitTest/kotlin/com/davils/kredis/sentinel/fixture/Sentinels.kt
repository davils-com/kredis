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

package com.davils.kredis.sentinel.fixture

import com.davils.kollect.core.MeterRegistry
import com.davils.kollect.core.name.MetricName
import com.davils.kollect.core.snapshot.SumPoint
import com.davils.konnect.core.port.Port
import com.davils.kore.core.outcome.Outcome
import com.davils.kredis.core.command.Command
import com.davils.kredis.core.command.Key
import com.davils.kredis.core.command.Safety
import com.davils.kredis.core.command.command
import com.davils.kredis.core.endpoint.Host
import com.davils.kredis.core.endpoint.ServerAddress
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.reply.Decoders
import com.davils.kredis.sentinel.Sentinel
import com.davils.kredis.sentinel.SentinelBuilder
import com.davils.kredis.sentinel.internal.PeerConnector
import io.kotest.core.test.TestScope
import io.kotest.engine.coroutines.backgroundScope
import io.kotest.engine.coroutines.testScheduler
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher

internal const val HOST: String = "127.0.0.1"
internal const val MASTER: String = "mymaster"

private const val FIRST_SENTINEL: Int = 26_379
private const val SECOND_SENTINEL: Int = 26_380
private const val THIRD_SENTINEL: Int = 26_381
private const val PRIMARY_PORT: Int = 6_379
private const val REPLICA_PORT: Int = 6_380
private const val SPARE_PORT: Int = 6_381

internal val S1: ServerAddress = addressOf(FIRST_SENTINEL)
internal val S2: ServerAddress = addressOf(SECOND_SENTINEL)
internal val S3: ServerAddress = addressOf(THIRD_SENTINEL)
internal val P: ServerAddress = addressOf(PRIMARY_PORT)
internal val R: ServerAddress = addressOf(REPLICA_PORT)
internal val Q: ServerAddress = addressOf(SPARE_PORT)

internal fun addressOf(port: Int, host: String = HOST): ServerAddress = ServerAddress(Host.parse(host), Port(port))

@OptIn(ExperimentalCoroutinesApi::class)
internal fun TestScope.connectorOf(world: FakeWorld): FakeConnector =
    FakeConnector(world = world, scope = backgroundScope, dispatcher = UnconfinedTestDispatcher(testScheduler))

@OptIn(ExperimentalCoroutinesApi::class)
internal fun TestScope.sentinelOf(
    connector: PeerConnector,
    configure: SentinelBuilder.() -> Unit = { sentinel(HOST, S1.port) },
): Sentinel {
    val builder = SentinelBuilder()
    builder.configure()
    return Sentinel(
        configuration = builder.build(),
        connector = connector,
        parent = backgroundScope,
        dispatcher = UnconfinedTestDispatcher(testScheduler),
    )
}

internal fun write(key: String): Command<String> = command(FakeWorld.WRITE, Decoders.text, Safety.Idempotent) {
    key(Key.of(key))
}

internal fun read(key: String): Command<String> = command("GET", Decoders.text, Safety.ReadOnly) { key(Key.of(key)) }

internal fun served(address: ServerAddress): Outcome<String, ClientFailure> = Outcome.Success(address.toString())

internal fun MeterRegistry.valueOf(name: String, vararg labels: String): Double? {
    val snapshot = snapshot()
    val points = snapshot.family(MetricName.of(name))?.points.orEmpty()
    val point = points.firstOrNull { found -> found.labels.values.containsAll(labels.toList()) }
    return (point as? SumPoint)?.value
}
