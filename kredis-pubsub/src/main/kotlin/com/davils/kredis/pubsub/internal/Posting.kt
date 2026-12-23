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

package com.davils.kredis.pubsub.internal

import com.davils.kredis.core.command.command
import com.davils.kredis.core.reply.Decoders

private const val BATCH: Int = 1_024

internal suspend fun PushConnection.posted(topics: Set<Topic>, isSubscribing: Boolean) {
    topics.groupBy(Topic::kind).forEach { (kind, grouped) ->
        val name = kind.subscribe.takeIf { isSubscribing } ?: kind.unsubscribe
        grouped.chunked(BATCH).forEach { batch ->
            post(command(name, Decoders.unit) { batch.forEach { topic -> bytes(topic.name) } })
        }
    }
}
