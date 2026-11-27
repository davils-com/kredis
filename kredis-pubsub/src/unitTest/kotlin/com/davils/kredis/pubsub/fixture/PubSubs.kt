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

package com.davils.kredis.pubsub.fixture

import com.davils.kollect.core.MeterRegistry
import com.davils.kollect.core.name.MetricName
import com.davils.kollect.core.snapshot.GaugePoint
import com.davils.kollect.core.snapshot.SumPoint
import com.davils.kore.core.outcome.Outcome
import com.davils.kredis.core.reply.Reply
import com.davils.kredis.pubsub.PubSub
import com.davils.kredis.pubsub.PubSubBuilder
import com.davils.kredis.pubsub.internal.PushConnector
import io.kotest.core.test.TestScope
import io.kotest.engine.coroutines.backgroundScope
import kotlinx.io.bytestring.encodeToByteString

internal const val CLIENT: String = "default"

internal fun TestScope.pubSubOf(connector: PushConnector, configure: PubSubBuilder.() -> Unit = {}): PubSub {
    val builder = PubSubBuilder()
    builder.configure()
    return PubSub(configuration = builder.build(), connector = connector, parent = backgroundScope, client = CLIENT)
}

internal fun connected(vararg connections: ScriptedConnection): ScriptedConnector =
    ScriptedConnector(connections.map { connection -> Outcome.Success(connection) })

internal fun push(vararg parts: String): Reply.Push =
    Reply.Push(parts.map { part -> Reply.Bulk(part.encodeToByteString()) })

internal fun MeterRegistry.valueOf(name: String): Double? {
    val snapshot = snapshot()
    val point = snapshot.family(MetricName.of(name))?.run { points.singleOrNull() }
    return (point as? SumPoint)?.value ?: (point as? GaugePoint)?.value
}
