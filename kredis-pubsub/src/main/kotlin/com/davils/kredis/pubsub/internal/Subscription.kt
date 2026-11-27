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

package com.davils.kredis.pubsub.internal

import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kore.core.validation.validateOrThrow
import com.davils.kredis.pubsub.ViolationCodes
import kotlinx.io.bytestring.ByteString

internal class Subscription private constructor(
    private val kind: TopicKind,
    private val maxTopics: Int,
    val names: List<ByteString>,
) : Validatable {
    val topics: Set<Topic> get() = names.mapTo(LinkedHashSet()) { name -> Topic(kind, name) }

    override fun ValidationScope.validate() {
        if (names.size !in 1..maxTopics) {
            return fail(::names, "must name 1 to $maxTopics topics", ViolationCodes.INVALID_SUBSCRIPTION)
        }
        each(::names, names) { name ->
            if (name.size == 0) fail("must not be empty", ViolationCodes.INVALID_CHANNEL)
        }
    }

    companion object {
        private const val SUBJECT: String = "subscription"

        fun of(kind: TopicKind, names: List<ByteString>, maxTopics: Int): Set<Topic> {
            val subscription = Subscription(kind = kind, maxTopics = maxTopics, names = names)
            return subscription.validateOrThrow(SUBJECT).topics
        }
    }
}
