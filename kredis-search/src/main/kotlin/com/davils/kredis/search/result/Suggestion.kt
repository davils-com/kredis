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

package com.davils.kredis.search.result

/**
 * A completion of an auto-complete dictionary. Its `toString` never shows the text.
 *
 * @property text the completion.
 * @property score its score, or `null` unless the request asked for scores.
 * @since 1.0.0
 */
public class Suggestion(public val text: String, public val score: Double?) {
    private val identity: List<Any?> get() = listOf(text, score)

    override fun equals(other: Any?): Boolean = other is Suggestion && other.identity == identity

    override fun hashCode(): Int = identity.hashCode()

    override fun toString(): String = "Suggestion(isScored=${score != null})"
}
