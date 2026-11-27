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

@file:Suppress("ForbiddenImport")

package com.davils.kredis.core.internal.transport.tls.fixture

import java.nio.ByteBuffer
import java.util.concurrent.ConcurrentLinkedQueue
import javax.net.ssl.SSLEngine
import javax.net.ssl.SSLEngineResult
import javax.net.ssl.SSLSession

internal class ScriptedEngine(private val real: SSLEngine) : SSLEngine() {
    val unwraps: ConcurrentLinkedQueue<SSLEngineResult.Status> = ConcurrentLinkedQueue()

    val tasks: ConcurrentLinkedQueue<Runnable> = ConcurrentLinkedQueue()

    override fun wrap(srcs: Array<out ByteBuffer>, offset: Int, length: Int, dst: ByteBuffer): SSLEngineResult {
        val result = real.wrap(srcs, offset, length, dst)
        if (tasks.isEmpty()) return result
        return SSLEngineResult(
            result.status,
            SSLEngineResult.HandshakeStatus.NEED_TASK,
            result.bytesConsumed(),
            result.bytesProduced(),
        )
    }

    override fun unwrap(src: ByteBuffer, dsts: Array<out ByteBuffer>, offset: Int, length: Int): SSLEngineResult {
        val forced = unwraps.poll() ?: return real.unwrap(src, dsts, offset, length)
        return SSLEngineResult(forced, real.handshakeStatus, 0, 0)
    }

    override fun getDelegatedTask(): Runnable? = tasks.poll() ?: real.delegatedTask

    override fun closeInbound() {
        real.closeInbound()
    }

    override fun isInboundDone(): Boolean = real.isInboundDone

    override fun closeOutbound() {
        real.closeOutbound()
    }

    override fun isOutboundDone(): Boolean = real.isOutboundDone

    override fun getSupportedCipherSuites(): Array<String> = real.supportedCipherSuites

    override fun getEnabledCipherSuites(): Array<String> = real.enabledCipherSuites

    override fun setEnabledCipherSuites(suites: Array<out String>) {
        real.enabledCipherSuites = suites
    }

    override fun getSupportedProtocols(): Array<String> = real.supportedProtocols

    override fun getEnabledProtocols(): Array<String> = real.enabledProtocols

    override fun setEnabledProtocols(protocols: Array<out String>) {
        real.enabledProtocols = protocols
    }

    override fun getSession(): SSLSession = real.session

    override fun beginHandshake() {
        real.beginHandshake()
    }

    override fun getHandshakeStatus(): SSLEngineResult.HandshakeStatus = real.handshakeStatus

    override fun setUseClientMode(mode: Boolean) {
        real.useClientMode = mode
    }

    override fun getUseClientMode(): Boolean = real.useClientMode

    override fun setNeedClientAuth(need: Boolean) {
        real.needClientAuth = need
    }

    override fun getNeedClientAuth(): Boolean = real.needClientAuth

    override fun setWantClientAuth(want: Boolean) {
        real.wantClientAuth = want
    }

    override fun getWantClientAuth(): Boolean = real.wantClientAuth

    override fun setEnableSessionCreation(flag: Boolean) {
        real.enableSessionCreation = flag
    }

    override fun getEnableSessionCreation(): Boolean = real.enableSessionCreation
}
