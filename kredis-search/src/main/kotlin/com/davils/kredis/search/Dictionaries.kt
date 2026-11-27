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
import com.davils.kredis.core.command.Safety
import com.davils.kredis.core.command.checked
import com.davils.kredis.core.command.command
import com.davils.kredis.core.failure.ClientFailure
import com.davils.kredis.core.reply.Decoders
import com.davils.kredis.search.internal.HelperDecoders
import com.davils.kredis.search.internal.Naming

/**
 * The commands of the custom dictionaries the spelling correction of the search of Redis reads. Every term travels as
 * one argument. A command whose input is invalid is never built: its outcome is a `ClientFailure.Invalid`.
 *
 * @since 1.0.0
 */
public object Dictionaries {
    private const val SUBJECT: String = "dictionary"

    /**
     * Adds terms to a dictionary through `FT.DICTADD`.
     *
     * @param dictionary the name of the dictionary.
     * @param terms the terms, 1 to [Limits.MAX_TERMS], each 1 to [Limits.MAX_TERM_LENGTH] characters.
     * @return the command, whose value is the number of new terms, or why the input is invalid.
     * @since 1.0.0
     */
    public fun add(dictionary: String, terms: List<String>): Outcome<Command<Long>, ClientFailure> =
        changed(name = "FT.DICTADD", dictionary = dictionary, terms = terms)

    /**
     * Removes terms from a dictionary through `FT.DICTDEL`.
     *
     * @param dictionary the name of the dictionary.
     * @param terms the terms, 1 to [Limits.MAX_TERMS], each 1 to [Limits.MAX_TERM_LENGTH] characters.
     * @return the command, whose value is the number of removed terms, or why the input is invalid.
     * @since 1.0.0
     */
    public fun delete(dictionary: String, terms: List<String>): Outcome<Command<Long>, ClientFailure> =
        changed(name = "FT.DICTDEL", dictionary = dictionary, terms = terms)

    /**
     * Lists the terms of a dictionary through `FT.DICTDUMP`.
     *
     * @param dictionary the name of the dictionary.
     * @return the command, or why the input is invalid.
     * @since 1.0.0
     */
    public fun dump(dictionary: String): Outcome<Command<List<String>>, ClientFailure> =
        checked(SUBJECT, Naming(dictionary)) { naming ->
            command("FT.DICTDUMP", HelperDecoders.texts, Safety.ReadOnly) { token(naming.name) }
        }

    private fun changed(name: String, dictionary: String, terms: List<String>): Outcome<Command<Long>, ClientFailure> {
        val naming = Naming(dictionary, terms = terms)
        return checked(SUBJECT, naming) { checkedNaming ->
            command(name, Decoders.integer, Safety.Idempotent) {
                token(checkedNaming.name)
                terms.forEach(::token)
            }
        }
    }
}
