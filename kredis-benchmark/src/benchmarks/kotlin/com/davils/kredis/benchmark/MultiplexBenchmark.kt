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

package com.davils.kredis.benchmark

import com.davils.kredis.commands.Strings
import com.davils.kredis.core.command.Key
import com.davils.kredis.core.command.Value
import kotlinx.benchmark.Benchmark
import kotlinx.benchmark.Scope
import kotlinx.benchmark.Setup
import kotlinx.benchmark.State
import kotlinx.benchmark.TearDown
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll

@State(Scope.Benchmark)
class MultiplexBenchmark {
    private val command = Strings.get(Key.of("benchmark:multiplex"))
    private var loopback: Loopback? = null

    @Setup
    fun prepare() {
        val opened = Loopback(VALUE_BYTES)
        loopback = opened
        check(get(opened).size == CONCURRENCY) { "Not every concurrent call was answered" }
    }

    @TearDown
    fun release() {
        loopback?.close()
    }

    @Benchmark
    fun get(): List<Value?> = get(checkNotNull(loopback) { "No loopback is open" })

    private fun get(opened: Loopback): List<Value?> = opened.joined {
        val calls = List(CONCURRENCY) { async { opened.settled(opened.client.execute(command)) } }
        calls.awaitAll()
    }

    private companion object {
        private const val CONCURRENCY: Int = 64
        private const val VALUE_BYTES: Int = 64
    }
}
