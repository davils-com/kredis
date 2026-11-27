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

package com.davils.kredis.patterns.queue

import com.davils.kredis.core.Client
import com.davils.kredis.core.codec.Codec
import com.davils.kredis.patterns.internal.ClientCommands

/**
 * Builds a queue on [client]. Its blocking reads borrow a connection of the pool of [client] for each read through
 * `exclusive`, so the pool must hold a connection for every consumer that reads at once.
 *
 * @param V the type of the values.
 * @param client the client.
 * @param codec turns values into payloads and back.
 * @param configure describes the queue; a name and a consumer are required.
 * @return the queue.
 * @throws com.davils.kore.core.validation.report.ValidationException if the description has errors; every error is
 *   reported at once.
 * @since 1.0.0
 */
public fun <V> queue(client: Client, codec: Codec<V>, configure: QueueBuilder.() -> Unit): Queue<V> {
    val builder = QueueBuilder()
    builder.configure()
    return Queue(configuration = builder.build(), commands = ClientCommands(client), codec = codec)
}
