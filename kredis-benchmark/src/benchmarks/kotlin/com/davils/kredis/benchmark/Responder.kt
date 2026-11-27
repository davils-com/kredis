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

import java.net.InetSocketAddress
import java.net.StandardSocketOptions
import java.nio.channels.AsynchronousChannelGroup
import java.nio.channels.AsynchronousServerSocketChannel
import java.nio.channels.AsynchronousSocketChannel
import java.nio.channels.CompletionHandler
import java.util.concurrent.Executors

internal class Responder(valueSize: Int) : AutoCloseable {
    private val group: AsynchronousChannelGroup =
        AsynchronousChannelGroup.withFixedThreadPool(THREADS, Executors.defaultThreadFactory())

    private val server: AsynchronousServerSocketChannel =
        AsynchronousServerSocketChannel.open(group).bind(InetSocketAddress(LOOPBACK, 0))

    private val answers = Answers(valueSize)

    private val accepting = object : CompletionHandler<AsynchronousSocketChannel, Unit> {
        override fun completed(result: AsynchronousSocketChannel, attachment: Unit) {
            result.setOption(StandardSocketOptions.TCP_NODELAY, true)
            Session(channel = result, answers = answers).start()
            accept()
        }

        override fun failed(exc: Throwable, attachment: Unit) = Unit
    }

    val host: String = LOOPBACK

    val port: Int get() = (server.localAddress as InetSocketAddress).port

    init {
        accept()
    }

    override fun close() {
        server.close()
        group.shutdownNow()
    }

    private fun accept() {
        server.accept(Unit, accepting)
    }

    private companion object {
        private const val THREADS: Int = 2
        private const val LOOPBACK: String = "127.0.0.1"
    }
}
