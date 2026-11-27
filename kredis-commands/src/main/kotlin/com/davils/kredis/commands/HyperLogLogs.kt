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

package com.davils.kredis.commands

import com.davils.kredis.core.command.Command
import com.davils.kredis.core.command.Key
import com.davils.kredis.core.command.Safety
import com.davils.kredis.core.command.Value
import com.davils.kredis.core.command.command
import com.davils.kredis.core.reply.Decoders

/**
 * The commands of HyperLogLogs, which estimate how many distinct values they saw: `PFADD`, `PFCOUNT` and `PFMERGE`.
 * Every function only builds a command; run it through any `Commands`.
 *
 * @since 1.0.0
 */
public object HyperLogLogs {
    /**
     * `PFADD`: adds [values] to the HyperLogLog under [key].
     *
     * @param key the key.
     * @param values the values.
     * @return the command, which decodes whether the estimate changed.
     * @since 1.0.0
     */
    public fun add(key: Key, values: List<Value>): Command<Boolean> =
        command("PFADD", Decoders.boolean, Safety.Idempotent) {
            key(key)
            values(values)
        }

    /**
     * `PFCOUNT`: the estimate of the distinct values of [keys] together.
     *
     * @param keys the keys; Redis refuses an empty list.
     * @return the command, which decodes the estimate.
     * @since 1.0.0
     */
    public fun count(keys: List<Key>): Command<Long> =
        command("PFCOUNT", Decoders.integer, Safety.ReadOnly) { keys(keys) }

    /**
     * `PFMERGE`: merges [keys] into [target].
     *
     * @param target the key of the merged HyperLogLog.
     * @param keys the keys to merge.
     * @return the command.
     * @since 1.0.0
     */
    public fun merge(target: Key, keys: List<Key>): Command<Unit> = command("PFMERGE", Decoders.ok, Safety.Idempotent) {
        key(target)
        keys(keys)
    }
}
