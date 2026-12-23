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

package com.davils.kredis.core.internal.transport.fixture

import com.davils.kore.core.outcome.getOrNull
import com.davils.kredis.core.internal.transport.nio.SocketIo
import com.davils.kredis.core.internal.transport.tls.TlsChannel
import com.davils.kredis.fixture.pki.TestPki
import com.davils.krypt.keystore.Identities
import com.davils.krypt.primitive.Crypto
import com.davils.krypt.tls.NamedGroup
import com.davils.krypt.tls.TlsContext
import com.davils.krypt.tls.TlsRole
import com.davils.krypt.x509.Certificates
import kotlinx.coroutines.CoroutineDispatcher
import javax.net.ssl.SSLEngine

internal class TlsPeers private constructor(
    val clientSocket: MemorySocket,
    val serverSocket: MemorySocket,
    val clientEngine: ScriptedEngine,
    val serverEngine: SSLEngine,
    val client: TlsChannel,
    val server: TlsChannel,
) {
    companion object {
        private const val PORT: Int = 6379

        suspend fun of(
            dispatcher: CoroutineDispatcher,
            stranger: TestPki? = null,
            serverProtocols: List<String>? = null,
            clientGroups: List<NamedGroup>? = null,
            serverGroups: List<NamedGroup>? = null,
        ): TlsPeers {
            val pki = TestPki.shared()
            val trusted = stranger ?: pki
            val (clientSocket, serverSocket) = MemorySocket.pair()
            val isTls12Enabled = serverProtocols != null
            val identity = trusted.client("app")
            val clientContext = trusted.context(identity = identity) {
                this.isTls12Enabled = isTls12Enabled
                namedGroups = clientGroups
            }
            val clientEngine = ScriptedEngine(clientContext.createEngine(TestPki.HOST, PORT))
            val serverContext = serverContextOf(pki, isTls12Enabled, serverGroups)
            val serverEngine = serverContext.createEngine(TestPki.HOST, PORT)
            serverProtocols?.let { protocols -> serverEngine.enabledProtocols = protocols.toTypedArray() }
            return TlsPeers(
                clientSocket = clientSocket,
                serverSocket = serverSocket,
                clientEngine = clientEngine,
                serverEngine = serverEngine,
                client = TlsChannel(SocketIo(clientSocket), clientEngine, dispatcher),
                server = TlsChannel(SocketIo(serverSocket), serverEngine, dispatcher),
            )
        }

        private suspend fun serverContextOf(
            pki: TestPki,
            isTls12Enabled: Boolean,
            groups: List<NamedGroup>?,
        ): TlsContext {
            val crypto = Crypto()
            val material = pki.server()
            val keys = crypto.keys
            val key = keys.decodePrivatePem(material.key).getOrNull()
            val certificates = Certificates(crypto)
            val chain = certificates.decodePem(material.chain).getOrNull()
            val identities = Identities(crypto)
            val identity = identities.of(checkNotNull(key), checkNotNull(chain))
            return pki.context(identity = checkNotNull(identity.getOrNull()), role = TlsRole.Server) {
                this.isTls12Enabled = isTls12Enabled
                namedGroups = groups
            }
        }
    }
}
