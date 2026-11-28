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

import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kredis.core.ViolationCodes
import com.davils.kredis.core.endpoint.Host
import com.davils.krypt.tls.TlsContext
import com.davils.krypt.tls.TlsRole
import com.davils.krypt.tls.TlsVersion

/**
 * The TLS of a client as [TlsBuilder] describes it.
 *
 * @since 1.0.0
 */
public class TlsConfiguration internal constructor(builder: TlsBuilder) : Validatable {
    /**
     * The krypt context every connection uses, or `null` when TLS is switched off.
     *
     * @since 1.0.0
     */
    public val context: TlsContext? = builder.context

    /**
     * The name every connection sends and checks instead of the host it connects to, or `null`.
     *
     * @since 1.0.0
     */
    public val serverName: String? = builder.serverName

    /**
     * Whether TLS is switched off.
     *
     * @since 1.0.0
     */
    public val isDisabled: Boolean = builder.isDisabled

    /**
     * Whether the connections speak TLS.
     *
     * @since 1.0.0
     */
    public val isEnabled: Boolean get() = !isDisabled

    override fun ValidationScope.validate() {
        val name = serverName
        if (name != null && Host.parseOrNull(name) !is Host.Named) {
            fail(::serverName, "must be a host name", ViolationCodes.TLS_MISMATCH)
        }
        if (!isDisabled) return secured(context)
        warn(::isDisabled, "sends every connection in plain text", ViolationCodes.TLS_DISABLED)
        if (context != null) fail(::context, "is set, but TLS is switched off", ViolationCodes.TLS_MISMATCH)
    }

    private fun ValidationScope.secured(client: TlsContext?) {
        if (client == null) {
            fail(::context, "is required unless TLS is switched off", ViolationCodes.TLS_REQUIRED)
            return
        }
        val settings = client.configuration
        if (settings.role != TlsRole.Client) {
            fail(::context, "must be a context of the client role", ViolationCodes.TLS_MISMATCH)
        }
        if (!settings.isHostnameVerified) {
            fail(::context, "must verify the name of the server", ViolationCodes.TLS_UNVERIFIED)
        }
        if (TlsVersion.Tls12 in settings.versions) {
            fail(::context, "must offer TLS 1.3 only", ViolationCodes.TLS_OUTDATED)
        }
        if (settings.serverName != null) {
            fail(::context, "must leave the name of the server to serverName", ViolationCodes.TLS_MISMATCH)
        }
        if (!settings.trust.isSystemIncluded) return
        fail(
            ::context,
            "must not trust the trust store of the JDK, which lives on the file system",
            ViolationCodes.SYSTEM_TRUST,
        )
    }

    override fun toString(): String = "TlsConfiguration(isEnabled=$isEnabled, serverName=${serverName ?: "host"})"
}
