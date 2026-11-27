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

package com.davils.kredis.patterns.internal

import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.flatMap
import com.davils.kredis.core.Client
import com.davils.kredis.core.command.BlockingCommand
import com.davils.kredis.core.command.BlockingCommands
import com.davils.kredis.core.command.Command
import com.davils.kredis.core.failure.ClientFailure

internal class ClientCommands(private val client: Client) : BlockingCommands {
    override suspend fun <R> execute(command: Command<R>): Outcome<R, ClientFailure> = client.execute(command)

    override suspend fun <R> block(command: BlockingCommand<R>): Outcome<R, ClientFailure> {
        val leased = client.exclusive { block(command) }
        return leased.flatMap { result -> result }
    }
}
