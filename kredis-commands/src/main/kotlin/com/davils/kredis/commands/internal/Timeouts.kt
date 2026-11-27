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

package com.davils.kredis.commands.internal

import com.davils.kredis.core.command.BlockingCommand
import com.davils.kredis.core.command.Command
import com.davils.kredis.core.command.CommandBuilder
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

internal object Timeouts {
    private const val FOREVER: Long = 0
    private const val SHORTEST: Long = 1
    private const val MILLISECONDS_PER_SECOND: Long = 1_000
    private const val FRACTION_DIGITS: Int = 3
    private const val ZERO_DIGIT: Char = '0'

    fun millisecondsOf(timeout: Duration): Long {
        if (timeout == Duration.INFINITE) return FOREVER
        val whole = timeout.inWholeMilliseconds
        val isBelowResolution = timeout.isPositive() && whole == FOREVER
        return SHORTEST.takeIf { isBelowResolution } ?: whole
    }

    fun secondsOf(timeout: Duration): String {
        val milliseconds = millisecondsOf(timeout)
        if (milliseconds <= FOREVER) return milliseconds.toString()
        val fraction = (milliseconds % MILLISECONDS_PER_SECOND).toString()
        return "${milliseconds / MILLISECONDS_PER_SECOND}.${fraction.padStart(FRACTION_DIGITS, ZERO_DIGIT)}"
    }

    fun limitOf(timeout: Duration): Duration? {
        val milliseconds = millisecondsOf(timeout)
        return milliseconds.takeIf { whole -> whole > FOREVER }?.milliseconds
    }

    fun <R> blocking(command: Command<R>, timeout: Duration): BlockingCommand<R> =
        BlockingCommand(command = command, timeout = limitOf(timeout))
}

internal fun CommandBuilder.seconds(timeout: Duration) {
    token(Timeouts.secondsOf(timeout))
}

internal fun CommandBuilder.milliseconds(timeout: Duration) {
    number(Timeouts.millisecondsOf(timeout))
}
