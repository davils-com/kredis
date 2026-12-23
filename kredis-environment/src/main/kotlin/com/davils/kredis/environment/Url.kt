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

package com.davils.kredis.environment

import com.davils.krypt.core.SecretText

/**
 * A `redis` or `rediss` URL, read by [Urls].
 *
 * @property isSecured whether the scheme is `rediss`, so the connections speak TLS.
 * @property host the host, without brackets.
 * @property port the port, or `null` for the default.
 * @property database the database, or `null` for the default.
 * @property username the user of the user information, or `null`.
 * @property password the password of the user information, decoded from percent encoding into a krypt `SecretText`
 *   that the URL hands on, or `null`. Two URLs compare their passwords in constant time, and the hash code
 *   only knows whether there is one.
 * @since 1.0.0
 */
public class Url internal constructor(
    public val isSecured: Boolean,
    public val host: String,
    public val port: Int?,
    public val database: Int?,
    public val username: String?,
    public val password: SecretText?,
) {
    override fun equals(other: Any?): Boolean = other is Url &&
        other.isSecured == isSecured &&
        other.host == host &&
        other.port == port &&
        other.database == database &&
        other.username == username &&
        other.password == password

    override fun hashCode(): Int = listOf(isSecured, host, port, database, username, password == null).hashCode()

    override fun toString(): String =
        "Url(secured=$isSecured, port=${port ?: DEFAULT}, database=${database ?: DEFAULT})"

    private companion object {
        const val DEFAULT: String = "default"
    }
}
