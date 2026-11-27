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

import com.davils.kredis.core.codec.Codec
import com.davils.kredis.core.reply.DecodeResult
import kotlinx.benchmark.Benchmark
import kotlinx.benchmark.Param
import kotlinx.benchmark.Scope
import kotlinx.benchmark.Setup
import kotlinx.benchmark.State
import kotlinx.io.bytestring.ByteString

@State(Scope.Benchmark)
class CodecBenchmark {
    @Param("Json", "Cbor", "Protobuf")
    var format: String = ""

    private val reading = Reading(
        sensor = "boiler-7",
        sequence = 1_048_576L,
        celsius = 71.25,
        tags = listOf("basement", "primary", "monitored"),
    )
    private var codec: Codec<Reading> = Format.Json.codec()
    private var encoded = ByteString()

    @Setup
    fun prepare() {
        codec = Format.valueOf(format).codec()
        encoded = codec.encode(reading)
        check(decode() == reading) { "The codec does not decode what it encoded" }
    }

    @Benchmark
    fun encode(): ByteString = codec.encode(reading)

    @Benchmark
    fun decode(): Any {
        val decoded = codec.decode(encoded) as? DecodeResult.Decoded
        return checkNotNull(decoded?.value) { "The codec rejected its own encoding" }
    }
}
