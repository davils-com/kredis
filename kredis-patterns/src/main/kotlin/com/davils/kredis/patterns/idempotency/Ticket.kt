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

package com.davils.kredis.patterns.idempotency

/**
 * The claim of one caller on a request: its key and an owner token drawn from secure randomness. Only the holder of
 * the ticket completes or abandons the request. Its `toString` shows neither the key nor the token.
 *
 * @property key the key of the request.
 * @property token the owner token, never shown.
 * @since 1.0.0
 */
public class Ticket internal constructor(public val key: String, internal val token: String) {
    override fun equals(other: Any?): Boolean = other is Ticket && other.key == key && other.token == token

    override fun hashCode(): Int = key.hashCode() * HASH_FACTOR + token.hashCode()

    override fun toString(): String = "Ticket"

    private companion object {
        private const val HASH_FACTOR: Int = 31
    }
}
