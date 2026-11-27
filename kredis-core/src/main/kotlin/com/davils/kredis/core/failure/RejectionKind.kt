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

package com.davils.kredis.core.failure

/**
 * Why a call was refused before it reached the server.
 *
 * @since 1.0.0
 */
public enum class RejectionKind {
    /**
     * The circuit breaker in front of the server is open.
     *
     * @since 1.0.0
     */
    CircuitOpen,

    /**
     * The bulkhead of the client is full.
     *
     * @since 1.0.0
     */
    Saturated,

    /**
     * The rate limiter of the client has no permit left.
     *
     * @since 1.0.0
     */
    RateLimited,
}
