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

internal object Outcomes {
    const val ACQUIRED: String = "acquired"
    const val BUSY: String = "busy"
    const val FAILED: String = "failed"
    const val LOST: String = "lost"
    const val ALLOWED: String = "allowed"
    const val DENIED: String = "denied"
    const val CLAIMED: String = "claimed"
    const val IN_PROGRESS: String = "in-progress"
    const val COMPLETED: String = "completed"
    const val DELIVERED: String = "delivered"
    const val EXPIRED: String = "expired"
    const val DEAD_LETTERED: String = "dead-lettered"
    const val INTERRUPTED: String = "interrupted"
}
