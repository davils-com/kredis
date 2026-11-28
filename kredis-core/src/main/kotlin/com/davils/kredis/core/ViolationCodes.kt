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

package com.davils.kredis.core

import com.davils.kore.core.validation.violation.ViolationCode

/**
 * The stable codes of the violations the configuration of a client reports.
 *
 * @since 1.0.0
 */
public object ViolationCodes {
    /**
     * A host is not a host name or an IP address, or uses port 0.
     *
     * @since 1.0.0
     */
    public val INVALID_HOST: ViolationCode = ViolationCode("kredis.invalid-host")

    /**
     * A database number is negative or above [Limits.MAX_DATABASE].
     *
     * @since 1.0.0
     */
    public val INVALID_DATABASE: ViolationCode = ViolationCode("kredis.invalid-database")

    /**
     * A name, such as the name of the client or of its connections, is invalid.
     *
     * @since 1.0.0
     */
    public val INVALID_NAME: ViolationCode = ViolationCode("kredis.invalid-name")

    /**
     * A duration is not positive, not finite or out of its range.
     *
     * @since 1.0.0
     */
    public val INVALID_DURATION: ViolationCode = ViolationCode("kredis.invalid-duration")

    /**
     * A size or a count is out of its range.
     *
     * @since 1.0.0
     */
    public val INVALID_SIZE: ViolationCode = ViolationCode("kredis.invalid-size")

    /**
     * TLS is on, but no context was given.
     *
     * @since 1.0.0
     */
    public val TLS_REQUIRED: ViolationCode = ViolationCode("kredis.tls-required")

    /**
     * The TLS settings contradict each other, such as a context of the server role, a context that names the server
     * itself or a context while TLS is off.
     *
     * @since 1.0.0
     */
    public val TLS_MISMATCH: ViolationCode = ViolationCode("kredis.tls-mismatch")

    /**
     * TLS is switched off, so every connection travels in plain text.
     *
     * @since 1.0.0
     */
    public val TLS_DISABLED: ViolationCode = ViolationCode("kredis.tls-disabled")

    /**
     * The TLS context trusts the anchors of the JDK, which would make Kredis read the trust store of the JDK from the
     * file system.
     *
     * @since 1.0.0
     */
    public val SYSTEM_TRUST: ViolationCode = ViolationCode("kredis.system-trust")

    /**
     * The TLS context does not verify that the certificate of the server names the host, so any certificate its
     * trust accepts would do for any server.
     *
     * @since 1.0.0
     */
    public val TLS_UNVERIFIED: ViolationCode = ViolationCode("kredis.tls-unverified")

    /**
     * The TLS context offers a protocol version older than TLS 1.3, such as TLS 1.2.
     *
     * @since 1.0.0
     */
    public val TLS_OUTDATED: ViolationCode = ViolationCode("kredis.tls-outdated")

    /**
     * Credentials would be sent over a connection without TLS.
     *
     * @since 1.0.0
     */
    public val PLAINTEXT_CREDENTIALS: ViolationCode = ViolationCode("kredis.plaintext-credentials")

    /**
     * A feature needs RESP3, such as client tracking, but the client speaks RESP2.
     *
     * @since 1.0.0
     */
    public val PROTOCOL_REQUIRED: ViolationCode = ViolationCode("kredis.protocol-required")

    /**
     * An address is named twice, such as a replica that is also the primary.
     *
     * @since 1.0.0
     */
    public val DUPLICATE_ADDRESS: ViolationCode = ViolationCode("kredis.duplicate-address")

    /**
     * A prefix of client tracking is empty or covers another one.
     *
     * @since 1.0.0
     */
    public val INVALID_PREFIX: ViolationCode = ViolationCode("kredis.invalid-prefix")

    /**
     * A key, a channel, a pattern or another argument of a call is empty or too long.
     *
     * @since 1.0.0
     */
    public val INVALID_ARGUMENT: ViolationCode = ViolationCode("kredis.invalid-argument")

    /**
     * Failures carry texts of the server, which may repeat the arguments of a command.
     *
     * @since 1.0.0
     */
    public val DIAGNOSTICS_ENABLED: ViolationCode = ViolationCode("kredis.diagnostics-enabled")

    /**
     * A command of the setup of the connections is one that Kredis sends itself, one that changes the state of a
     * connection in a way Kredis cannot follow, such as `SUBSCRIBE`, `MULTI` or `CLIENT TRACKING`, one that blocks or
     * one with too many arguments.
     *
     * @since 1.0.0
     */
    public val INVALID_SETUP: ViolationCode = ViolationCode("kredis.invalid-setup")

    /**
     * An entry of an address map names an invalid host, the port 0, no target or an address that is mapped twice.
     *
     * @since 1.0.0
     */
    public val INVALID_ADDRESS_MAP: ViolationCode = ViolationCode("kredis.invalid-address-map")
}
