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

import java.nio.ByteBuffer
import java.nio.channels.AsynchronousSocketChannel
import java.nio.channels.CompletionHandler

internal class Session(private val channel: AsynchronousSocketChannel, private val answers: Answers) {
    private val input: ByteBuffer = ByteBuffer.allocate(READ_BYTES)
    private val reader = CommandReader()

    private val reading = object : CompletionHandler<Int, Unit> {
        override fun completed(result: Int, attachment: Unit) = received(result)

        override fun failed(exc: Throwable, attachment: Unit) = closed()
    }

    private val writing = object : CompletionHandler<Int, ByteBuffer> {
        override fun completed(result: Int, attachment: ByteBuffer) = written(attachment)

        override fun failed(exc: Throwable, attachment: ByteBuffer) = closed()
    }

    fun start() = read()

    private fun read() {
        input.clear()
        channel.read(input, Unit, reading)
    }

    private fun received(count: Int) {
        if (count < 0) return closed()
        input.flip()
        val names = reader.namesOf(input)
        answered(answers.of(names))
    }

    private fun answered(output: ByteArray) {
        if (output.isEmpty()) return read()
        written(ByteBuffer.wrap(output))
    }

    private fun written(output: ByteBuffer) {
        if (!output.hasRemaining()) return read()
        channel.write(output, output, writing)
    }

    private fun closed() = channel.close()

    private companion object {
        private const val READ_BYTES: Int = 64 * 1_024
    }
}
