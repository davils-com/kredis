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

@file:OptIn(DavilsInternal::class)

package com.davils.kredis.search

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.outcome.Outcome
import com.davils.kredis.core.command.Command
import com.davils.kredis.core.command.Key
import com.davils.kredis.core.command.Safety
import com.davils.kredis.core.command.checked
import com.davils.kredis.core.command.command
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.reply.Decoders
import com.davils.kredis.search.internal.Completion
import com.davils.kredis.search.internal.HelperDecoders
import com.davils.kredis.search.result.Suggestion

/**
 * The commands of the auto-complete dictionaries of the search of Redis. Every text travels as one argument. A command
 * whose input is invalid is never built: its outcome is a `ClientFailure.Invalid`.
 *
 * @since 1.0.0
 */
public object Suggestions {
    /**
     * The most completions [get] returns unless another number is given.
     *
     * @since 1.0.0
     */
    public const val DEFAULT_MAX: Long = 5

    private const val SUBJECT: String = "suggestion"

    /**
     * Adds a completion through `FT.SUGADD`; with [isIncrement], running it twice increases the score twice.
     *
     * @param key the key of the dictionary.
     * @param text the completion, 1 to [Limits.MAX_TERM_LENGTH] characters.
     * @param score the score, finite and not negative.
     * @param isIncrement whether the score is added to the score the completion has.
     * @return the command, whose value is the size of the dictionary, or why the input is invalid.
     * @since 1.0.0
     */
    public fun add(
        key: Key,
        text: String,
        score: Double,
        isIncrement: Boolean = false,
    ): Outcome<Command<Long>, ClientFailure> = checked(SUBJECT, Completion(text, score = score)) { completion ->
        command("FT.SUGADD", Decoders.integer) {
            key(key)
            token(completion.text)
            number(score)
            if (isIncrement) token("INCR")
        }
    }

    /**
     * Completes a prefix through `FT.SUGGET`.
     *
     * @param key the key of the dictionary.
     * @param prefix the prefix, 1 to [Limits.MAX_TERM_LENGTH] characters.
     * @param max the most completions, from 1 to [Limits.MAX_SUGGESTIONS].
     * @param isFuzzy whether completions within one edit of the prefix count too.
     * @param isWithScores whether every completion carries its score.
     * @return the command, or why the input is invalid.
     * @since 1.0.0
     */
    public fun get(
        key: Key,
        prefix: String,
        max: Long = DEFAULT_MAX,
        isFuzzy: Boolean = false,
        isWithScores: Boolean = false,
    ): Outcome<Command<List<Suggestion>>, ClientFailure> = checked(
        SUBJECT,
        Completion(prefix, max = max),
    ) { completion ->
        command("FT.SUGGET", HelperDecoders.suggestions(isWithScores), Safety.ReadOnly) {
            key(key)
            token(completion.text)
            if (isFuzzy) token("FUZZY")
            if (isWithScores) token("WITHSCORES")
            token("MAX")
            number(max)
        }
    }

    /**
     * Removes a completion through `FT.SUGDEL`.
     *
     * @param key the key of the dictionary.
     * @param text the completion, 1 to [Limits.MAX_TERM_LENGTH] characters.
     * @return the command, whose value is whether the completion was there, or why the input is invalid.
     * @since 1.0.0
     */
    public fun delete(key: Key, text: String): Outcome<Command<Boolean>, ClientFailure> =
        checked(SUBJECT, Completion(text)) { completion ->
            command("FT.SUGDEL", Decoders.boolean, Safety.Idempotent) {
                key(key)
                token(completion.text)
            }
        }

    /**
     * Counts the completions of a dictionary through `FT.SUGLEN`.
     *
     * @param key the key of the dictionary.
     * @return the command.
     * @since 1.0.0
     */
    public fun count(key: Key): Command<Long> = command("FT.SUGLEN", Decoders.integer, Safety.ReadOnly) { key(key) }
}
