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

import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi

@OptIn(ExperimentalAtomicApi::class)
internal class Registry {
    private val sinks = AtomicReference<List<Sink>>(emptyList())

    val all: List<Sink> get() = sinks.load()

    val topics: Set<Topic> get() = topicsOf(sinks.load())

    val size: Int get() = sinks.load().size

    fun register(sink: Sink): Set<Topic> {
        val known = sinks.load()
        sinks.store(known + sink)
        return sink.topics - topicsOf(known)
    }

    fun unregister(sink: Sink): Set<Topic>? {
        val known = sinks.load().takeIf { found -> sink in found } ?: return null
        val remaining = known - sink
        sinks.store(remaining)
        return sink.topics - topicsOf(remaining)
    }

    fun sinksOf(topic: Topic): List<Sink> = sinks.load().filter { sink -> topic in sink.topics }

    private fun topicsOf(sinks: List<Sink>): Set<Topic> = sinks.flatMapTo(LinkedHashSet()) { sink -> sink.topics }
}
