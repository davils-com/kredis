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

package com.davils.kredis.core

import com.davils.knot.failure.FailureHandler
import com.davils.knot.failure.FailureOrigin
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.failure.attempted
import com.davils.kore.core.failure.isolated
import com.davils.kore.kheck.LogLevel
import com.davils.kore.kheck.Logger
import com.davils.kore.kheck.log
import com.davils.kore.kheck.record.LogEventBuilder

/**
 * Writes the records of one component of Kredis and hands the unexpected failures of its background work to a failure
 * handler of Knot. A logger or a handler that throws is contained and never breaks the component. Shared by the
 * modules of Kredis.
 *
 * @param root the logger; the records go to its child `kredis.<component>`.
 * @param failures the handler of unexpected failures, or `null` to only log them; its owner closes it.
 * @param component the component, such as `client`.
 * @param name the name of the instance of the component.
 * @since 2.0.0
 */
@DavilsInternal
public class Reporter(
    root: Logger,
    private val failures: FailureHandler?,
    private val component: String,
    private val name: String,
) {
    private val logger: Logger = isolated { childOf(root, component) }.getOrDefault(Logger.None)

    /**
     * Writes a record at [level]. [event] runs only while the level is enabled.
     *
     * @param level the level.
     * @param event sets the fields and returns the message, which is a constant text.
     * @since 2.0.0
     */
    public fun write(level: LogLevel, event: LogEventBuilder.() -> String) {
        isolated { logger.log(level) { event() } }
    }

    /**
     * Reports a failure of the background work [loop] that nobody expected: a record at `Error` with the type of
     * [cause] but without its message, which foreign code may have put a value into, and [cause] itself to the
     * failure handler, from the origin `redis-<component>-<loop>`.
     *
     * @param loop the background work, such as `heartbeat`.
     * @param cause the failure.
     * @since 2.0.0
     */
    public fun unexpected(loop: String, cause: Throwable) {
        write(LogLevel.Error) {
            field(name = "component", value = component)
            field(name = "name", value = name)
            field(name = "loop", value = loop)
            field(name = "error", value = cause.javaClass.name)
            "Background work of Kredis failed unexpectedly"
        }
        val origin = FailureOrigin.Component(kind = "redis-$component-$loop", name = name)
        isolated { failures?.submit(cause, origin) }
    }

    /**
     * Runs [block] and reports what it throws as [unexpected]; only the cancellation of the caller is thrown on.
     *
     * @param loop the background work.
     * @param block the work.
     * @since 2.0.0
     */
    public suspend fun guarded(loop: String, block: suspend () -> Unit) {
        attempted { block() }.onFailure { cause -> unexpected(loop, cause) }
    }

    private companion object {
        private const val ROOT: String = "kredis"

        private fun childOf(root: Logger, component: String): Logger {
            val kredis = root.child(ROOT)
            return kredis.child(component)
        }
    }
}
