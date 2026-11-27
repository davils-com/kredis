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

package com.davils.kredis.scripting

/**
 * What `FUNCTION RESTORE` does with the libraries the server has already.
 *
 * @property token the token of the policy.
 * @since 1.0.0
 */
public enum class RestorePolicy(internal val token: String) {
    /**
     * Adds the libraries of the dump and fails when one of them exists already; the default of the server.
     *
     * @since 1.0.0
     */
    Append("APPEND"),

    /**
     * Adds the libraries of the dump and replaces those that exist already.
     *
     * @since 1.0.0
     */
    Replace("REPLACE"),

    /**
     * Deletes every library first.
     *
     * @since 1.0.0
     */
    Flush("FLUSH"),
}
