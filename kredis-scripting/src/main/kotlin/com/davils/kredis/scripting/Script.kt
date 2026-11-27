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

package com.davils.kredis.scripting

import com.davils.kredis.core.reply.Decoder
import com.davils.kredis.scripting.internal.ScriptDigests
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi

/**
 * A Lua script of Redis with the decoder of its result. The server caches a script by the SHA-1 digest of its
 * source; the digest is computed once, on first use, and kept. SHA-1 serves here only as the name Redis gives the
 * script, never to protect anything. A script is immutable apart from that cache and safe to share between
 * coroutines. Its `toString` shows neither its source nor its digest.
 *
 * @param R the type of the decoded result.
 * @property source the Lua source.
 * @property decoder the decoder of the result.
 * @property isReadOnly whether the script only reads, so it runs as `EVAL_RO` and `EVALSHA_RO`, may run on a replica
 *   and may be tried again; the server refuses a read-only script that writes.
 * @since 1.0.0
 */
@OptIn(ExperimentalAtomicApi::class)
public class Script<out R>(
    public val source: String,
    public val decoder: Decoder<R>,
    public val isReadOnly: Boolean = false,
) {
    private val cached = AtomicReference<String?>(null)

    /**
     * The SHA-1 digest of [source] in lower case hexadecimal, as `SCRIPT LOAD` answers it.
     *
     * @return the digest.
     * @since 1.0.0
     */
    public suspend fun digest(): String {
        val known = cached.load()
        if (known != null) return known
        val computed = ScriptDigests.sha1Of(source)
        cached.store(computed)
        return computed
    }

    override fun equals(other: Any?): Boolean =
        other is Script<*> && other.source == source && other.decoder == decoder && other.isReadOnly == isReadOnly

    override fun hashCode(): Int = listOf(source, decoder, isReadOnly).hashCode()

    override fun toString(): String = "Script(${source.length} characters, isReadOnly=$isReadOnly)"
}
