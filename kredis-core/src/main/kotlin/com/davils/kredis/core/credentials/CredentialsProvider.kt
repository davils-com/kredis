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

/**
 * Hands out the credentials of every new connection, and of every running connection when the client authenticates
 * it again. A provider may fetch them from a vault or issue a short-lived token; it is called on the dispatcher of the
 * client and must not block. A failure of the provider fails the connection with a transient failure.
 *
 * @since 1.0.0
 */
public fun interface CredentialsProvider {
    /**
     * The credentials to authenticate with now.
     *
     * @return the credentials.
     * @since 1.0.0
     */
    public suspend fun credentials(): Credentials

    /**
     * Providers of fixed credentials.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * A provider that always hands out [credentials].
         *
         * @param credentials the credentials.
         * @return the provider.
         * @since 1.0.0
         */
        public fun of(credentials: Credentials): CredentialsProvider = CredentialsProvider { credentials }
    }
}
