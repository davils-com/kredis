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

package com.davils.kredis.core.credentials

import com.davils.krypt.core.SecretText

/**
 * What a connection authenticates with: an ACL user and its password, or a token a provider of identities issued in
 * its place.
 *
 * @property username the ACL user, or `null` for the user `default`.
 * @property password the password; Kredis reveals it only while it writes the handshake and never keeps a copy.
 * @since 1.0.0
 */
public class Credentials(public val username: String?, public val password: SecretText) {
    override fun equals(other: Any?): Boolean =
        other is Credentials && other.username == username && other.password === password

    override fun hashCode(): Int = listOf(username, System.identityHashCode(password)).hashCode()

    override fun toString(): String = "Credentials(username=${username ?: "default"})"
}
