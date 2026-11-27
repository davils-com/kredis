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
 * Runs commands, blocking ones included, on a connection of its own.
 *
 * @since 1.0.0
 */
public interface BlockingCommands : Commands {
    /**
     * Runs [command], waiting for its timeout on top of the command timeout of the client.
     *
     * @param R the type of the decoded reply.
     * @param command the command.
     * @return the decoded reply, or why the command failed.
     * @since 1.0.0
     */
    public suspend fun <R> block(command: BlockingCommand<R>): Outcome<R, ClientFailure>
}
