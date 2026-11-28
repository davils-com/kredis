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

package com.davils.kredis.core.tls

import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.dsl.ValidatingBuilder
import com.davils.krypt.tls.TlsContext

/**
 * Secures the connections of a client with TLS. Every connection speaks TLS through a krypt `TlsContext` of the role
 * `Client`, which decides the protocol versions, the trust anchors, the pins, the revocation checks, the client
 * certificate and the check of the host name; Kredis reads no trust store of its own and refuses a context that
 * includes the trust store of the JDK. TLS can only be switched off explicitly.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class TlsBuilder internal constructor() : ValidatingBuilder<TlsConfiguration>() {
    override val subject: String get() = "tls"

    /**
     * The krypt context every connection uses; required unless TLS is switched off. The application keeps it and
     * rotates its material through `TlsContext.rotate`, which every new connection picks up. A context that does
     * not verify the host name of the server, that offers TLS 1.2 or that names the server itself, which would
     * override [serverName] and the host of every node, is refused, and a connection whose handshake settles on
     * another version than TLS 1.3 fails.
     *
     * @since 1.0.0
     */
    public var context: TlsContext? = null
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The name every connection sends as its server name and checks the certificate of the server against, or `null`
     * to use the host of the address it connects to, the default. A cluster or a sentinel announces its nodes by IP
     * address; this name lets their certificates carry a host name instead.
     *
     * @since 1.0.0
     */
    public var serverName: String? = null
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * Whether TLS is switched off, so every connection travels in plain text; off by default, and reported as a
     * warning when it is on. Credentials are never sent without TLS unless the client explicitly allows it.
     *
     * @since 1.0.0
     */
    public var isDisabled: Boolean = false
        set(value) {
            checkOpen()
            field = value
        }

    override fun assemble(): TlsConfiguration = TlsConfiguration(this)
}
