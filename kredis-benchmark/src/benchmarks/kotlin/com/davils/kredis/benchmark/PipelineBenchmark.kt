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
import com.davils.kredis.core.command.Command
import com.davils.kredis.core.command.Key
import com.davils.kredis.core.command.Value
import com.davils.kredis.core.execution.Queued
import kotlinx.benchmark.Benchmark
import kotlinx.benchmark.Scope
import kotlinx.benchmark.Setup
import kotlinx.benchmark.State
import kotlinx.benchmark.TearDown

@State(Scope.Benchmark)
class PipelineBenchmark {
    private val value = Value.of("pipelined")
    private val commands: List<Command<Boolean>> =
        List(COMMANDS) { index -> Strings.set(key = Key.of("benchmark:pipeline:$index"), value = value) }
    private var loopback: Loopback? = null

    @Setup
    fun prepare() {
        val opened = Loopback(VALUE_BYTES)
        loopback = opened
        check(set(opened).size == COMMANDS) { "The pipeline did not queue every command" }
    }

    @TearDown
    fun release() {
        loopback?.close()
    }

    @Benchmark
    fun set(): List<Queued<Boolean>> = set(checkNotNull(loopback) { "No loopback is open" })

    private fun set(opened: Loopback): List<Queued<Boolean>> = opened.joined {
        val outcome = opened.client.pipeline { commands.map { command -> queue(command) } }
        opened.settled(outcome)
    }

    private companion object {
        private const val COMMANDS: Int = 100
        private const val VALUE_BYTES: Int = 64
    }
}
