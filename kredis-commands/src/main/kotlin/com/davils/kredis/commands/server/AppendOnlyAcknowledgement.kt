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

package com.davils.kredis.commands.server

/**
 * How many servers wrote the writes of a connection to their append-only file, as `WAITAOF` answers.
 *
 * @property local whether the server of the connection did: `1` when it did and `0` when it did not.
 * @property replicas how many replicas did.
 * @since 1.0.0
 */
public class AppendOnlyAcknowledgement(public val local: Long, public val replicas: Long) {
    override fun equals(other: Any?): Boolean =
        other is AppendOnlyAcknowledgement && other.local == local && other.replicas == replicas

    override fun hashCode(): Int = local.hashCode() * HASH_FACTOR + replicas.hashCode()

    override fun toString(): String = "AppendOnlyAcknowledgement(local=$local, replicas=$replicas)"

    private companion object {
        private const val HASH_FACTOR: Int = 31
    }
}
