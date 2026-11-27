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
import kotlinx.benchmark.Benchmark
import kotlinx.benchmark.Param
import kotlinx.benchmark.Scope
import kotlinx.benchmark.Setup
import kotlinx.benchmark.State
import kotlinx.benchmark.TearDown
import kotlinx.io.bytestring.ByteString

@State(Scope.Benchmark)
class RoundTripBenchmark {
    @Param("64", "16384")
    var size: Int = 0

    private val command = Strings.get(Key.of("benchmark:round-trip"))
    private var loopback: Loopback? = null

    @Setup
    fun prepare() {
        val opened = Loopback(size)
        loopback = opened
        val value = get(opened)
        check(value?.size == size) { "The responder answered a value of the wrong size" }
    }

    @TearDown
    fun release() {
        loopback?.close()
    }

    @Benchmark
    fun get(): ByteString? = get(checkNotNull(loopback) { "No loopback is open" })

    private fun get(opened: Loopback): ByteString? = opened.joined {
        val value = opened.settled(opened.client.execute(command))
        value?.bytes
    }
}
