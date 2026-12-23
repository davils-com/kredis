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

package com.davils.kredis.core.internal.connection

import com.davils.kredis.core.failure.ClientFailure
import java.util.concurrent.ConcurrentLinkedQueue

internal class Recorder : ConnectionListener {
    val events = ConcurrentLinkedQueue<String>()

    override fun orphaned(connection: Long) {
        events += "orphaned"
    }

    override fun lost(node: String, connection: Long, failure: ClientFailure) {
        events += "lost:$failure"
    }

    override fun pushDropped(connection: Long) {
        events += "dropped"
    }

    override fun unreadable(cause: Throwable) {
        events += "unreadable:${cause.message.orEmpty()}"
    }
}
