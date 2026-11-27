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

package com.davils.kredis.patterns.queue

/**
 * Why an entry of a [Queue] was moved to its dead letters; the dead letter carries it in its `reason` field.
 *
 * @property id the word of the reason in the dead letter.
 * @since 1.0.0
 */
public enum class DeadLetterReason(public val id: String) {
    /**
     * The entry was delivered as often as the queue allows without being acknowledged.
     *
     * @since 1.0.0
     */
    Exhausted("exhausted"),

    /**
     * A consumer rejected the entry.
     *
     * @since 1.0.0
     */
    Rejected("rejected"),

    /**
     * The payload of the entry is missing or the codec of the queue cannot decode it.
     *
     * @since 1.0.0
     */
    Unreadable("unreadable"),
}
