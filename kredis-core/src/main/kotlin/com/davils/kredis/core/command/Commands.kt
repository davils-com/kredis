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

package com.davils.kredis.core.command

import com.davils.kore.core.outcome.Outcome
import com.davils.kredis.core.failure.ClientFailure

/**
 * Runs commands. A client, a node of a cluster, an exclusive scope and a transaction all run commands; the modules of
 * Kredis build their commands for any of them.
 *
 * @since 1.0.0
 */
public interface Commands {
    /**
     * Runs [command] and decodes its reply.
     *
     * @param R the type of the decoded reply.
     * @param command the command.
     * @return the decoded reply, or why the command failed; an error reply of the server is a
     *   `ClientFailure.Server`.
     * @since 1.0.0
     */
    public suspend fun <R> execute(command: Command<R>): Outcome<R, ClientFailure>
}
