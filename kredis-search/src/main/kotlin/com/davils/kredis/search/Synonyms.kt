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
import com.davils.kredis.search.internal.SynonymGroup

/**
 * The commands of the synonym groups of an index of the search of Redis. Every term travels as one argument. A
 * command whose input is invalid is never built: its outcome is a `ClientFailure.Invalid`.
 *
 * @since 1.0.0
 */
public object Synonyms {
    private const val SUBJECT: String = "synonyms"

    /**
     * Adds terms to a synonym group through `FT.SYNUPDATE`, creating the group when it is missing.
     *
     * @param index the name of the index.
     * @param group the id of the group.
     * @param terms the terms, 1 to [Limits.MAX_TERMS], each 1 to [Limits.MAX_TERM_LENGTH] characters; the first must
     *   not be `SKIPINITIALSCAN` in any case, which the server would read as its option instead.
     * @return the command, or why the input is invalid.
     * @since 1.0.0
     */
    public fun update(index: String, group: String, terms: List<String>): Outcome<Command<Unit>, ClientFailure> =
        checked(SUBJECT, SynonymGroup(index = index, group = group, terms = terms)) { synonyms ->
            command("FT.SYNUPDATE", Decoders.ok, Safety.Idempotent) {
                token(synonyms.index)
                token(group)
                terms.forEach(::token)
            }
        }

    /**
     * Lists the synonym groups of an index through `FT.SYNDUMP`.
     *
     * @param index the name of the index.
     * @return the command, whose value maps every term to the ids of its groups, or why the input is invalid.
     * @since 1.0.0
     */
    public fun dump(index: String): Outcome<Command<Map<String, List<String>>>, ClientFailure> =
        checked(SUBJECT, Naming(index)) { naming ->
            command("FT.SYNDUMP", HelperDecoders.synonyms, Safety.ReadOnly) { token(naming.name) }
        }
}
