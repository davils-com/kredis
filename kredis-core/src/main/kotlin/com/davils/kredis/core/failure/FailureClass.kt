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
 * How a failure relates to the command it ended.
 *
 * @since 1.0.0
 */
public enum class FailureClass {
    /**
     * The command did not reach the server or the server refused it before running it, so trying again is safe.
     *
     * @since 1.0.0
     */
    Transient,

    /**
     * Trying again would fail the same way, such as a wrong type or a missing permission.
     *
     * @since 1.0.0
     */
    Permanent,

    /**
     * The command may or may not have run: it was written, but its reply never arrived.
     *
     * @since 1.0.0
     */
    Uncertain,
}
