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

import com.davils.kollect.core.MeterRegistry
import com.davils.kollect.core.name.MetricName
import com.davils.kollect.core.snapshot.SumPoint
import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.failureOrNull
import com.davils.kore.core.outcome.getOrNull
import com.davils.kredis.cluster.Cluster
import com.davils.kredis.cluster.ClusterBuilder
import com.davils.kredis.cluster.internal.PeerConnector
import com.davils.kredis.cluster.topology.Topology
import com.davils.kredis.core.command.Command
import com.davils.kredis.core.command.Key
import com.davils.kredis.core.command.Safety
import com.davils.kredis.core.command.command
import com.davils.kredis.core.endpoint.ServerAddress
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.failure.ErrorCode
import com.davils.kredis.core.failure.UnavailableReason
import com.davils.kredis.core.reply.Decoders
import io.kotest.core.test.TestScope
import io.kotest.engine.coroutines.backgroundScope
import io.kotest.engine.coroutines.testScheduler
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher

@OptIn(ExperimentalCoroutinesApi::class)
internal fun TestScope.connectorOf(cluster: FakeCluster, isTls: Boolean = false): FakeConnector = FakeConnector(
    cluster = cluster,
    scope = backgroundScope,
    dispatcher = UnconfinedTestDispatcher(testScheduler),
    isTls = isTls,
)

@OptIn(ExperimentalCoroutinesApi::class)
internal fun TestScope.clusterOf(
    connector: PeerConnector,
    configure: ClusterBuilder.() -> Unit = { seed(HOST, A.port) },
): Cluster {
    val builder = ClusterBuilder()
    builder.configure()
    return Cluster(
        configuration = builder.build(),
        connector = connector,
        parent = backgroundScope,
        dispatcher = UnconfinedTestDispatcher(testScheduler),
    )
}

internal fun Outcome<*, ClientFailure>.serverCode(): ErrorCode? = (failureOrNull() as? ClientFailure.Server)?.code

internal suspend fun Cluster.refreshed(): Topology = refresh().getOrNull() ?: Topology.EMPTY

internal fun get(key: String): Command<String> = command("GET", Decoders.text, Safety.ReadOnly) { key(Key.of(key)) }

internal fun set(key: String): Command<String> = command("SET", Decoders.text, Safety.Idempotent) {
    key(Key.of(key))
    token("value")
}

internal fun keys(vararg names: String): Command<String> =
    command("MGET", Decoders.text, Safety.ReadOnly) { keys(names.map(Key::of)) }

internal fun failing(key: String): Command<String> =
    command(FakeCluster.ERROR, Decoders.text, Safety.ReadOnly) { key(Key.of(key)) }

internal val UNSERVED: Outcome<Nothing, ClientFailure> =
    Outcome.Failure(ClientFailure.Unavailable(UnavailableReason.SlotUnserved))

internal val ping: Command<String> = command("PING", Decoders.text, Safety.ReadOnly)

internal fun served(address: ServerAddress): Outcome<String, ClientFailure> = Outcome.Success(address.toString())

internal fun MeterRegistry.valueOf(name: String, vararg labels: String): Double? {
    val snapshot = snapshot()
    val points = snapshot.family(MetricName.of(name))?.points.orEmpty()
    val point = points.firstOrNull { found -> found.labels.values.containsAll(labels.toList()) }
    return (point as? SumPoint)?.value
}
