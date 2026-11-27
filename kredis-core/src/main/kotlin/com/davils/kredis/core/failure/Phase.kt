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
 * Where a call stood when it failed.
 *
 * @property classification what a failure in this phase means for the command.
 * @since 1.0.0
 */
public enum class Phase(public val classification: FailureClass) {
    /**
     * Waiting for a connection or for a permit of the client; the command never left the process.
     *
     * @since 1.0.0
     */
    Admission(FailureClass.Transient),

    /**
     * Opening the socket and the TLS session.
     *
     * @since 1.0.0
     */
    Connect(FailureClass.Transient),

    /**
     * Greeting the server and authenticating.
     *
     * @since 1.0.0
     */
    Handshake(FailureClass.Transient),

    /**
     * Writing the command; part of it may have reached the server.
     *
     * @since 1.0.0
     */
    Write(FailureClass.Uncertain),

    /**
     * Waiting for the reply of a command that was written.
     *
     * @since 1.0.0
     */
    Reply(FailureClass.Uncertain),
}
