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

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.dsl.ValidatingBuilder
import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.validation.Validatable
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.internal.validation.Checked

/**
 * Runs a command whose input was validated when it was built, such as the commands of the search, the time series
 * and the probabilistic structures; a command that could not be built fails with its own failure, typically
 * `ClientFailure.Invalid`, and nothing is sent.
 *
 * @param R the type of the decoded reply.
 * @param command the command, or why it could not be built.
 * @return the decoded reply, or why the command could not be built or failed.
 * @since 1.0.0
 */
public suspend fun <R> Commands.execute(command: Outcome<Command<R>, ClientFailure>): Outcome<R, ClientFailure> =
    when (command) {
        is Outcome.Success -> execute(command.value)
        is Outcome.Failure -> command
    }

/**
 * Validates this builder and builds the command from its value, for the modules of Kredis whose commands take a
 * description.
 *
 * @param T the type of the value of the builder.
 * @param R the type of the decoded reply.
 * @param command builds the command from the validated value.
 * @return the command, or `ClientFailure.Invalid` with every violation of the builder.
 * @since 1.0.0
 */
@DavilsInternal
public fun <T : Validatable, R> ValidatingBuilder<T>.commandOf(
    command: (T) -> Command<R>,
): Outcome<Command<R>, ClientFailure> {
    val report = validate()
    if (!report.isValid) return Outcome.Failure(ClientFailure.Invalid(report))
    return Outcome.Success(command(build()))
}

/**
 * Validates [input] and builds the command from it, for the modules of Kredis whose commands take a value that
 * validates itself.
 *
 * @param T the type of the input.
 * @param R the type of the decoded reply.
 * @param subject names the input in the report of the violations.
 * @param input the input.
 * @param command builds the command from the validated input.
 * @return the command, or `ClientFailure.Invalid` with every violation of [input].
 * @since 1.0.0
 */
@DavilsInternal
public fun <T : Validatable, R> checked(
    subject: String,
    input: T,
    command: (T) -> Command<R>,
): Outcome<Command<R>, ClientFailure> = Checked(input, subject).commandOf(command)
