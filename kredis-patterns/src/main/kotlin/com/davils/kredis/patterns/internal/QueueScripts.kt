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

import com.davils.kredis.core.reply.Decoders
import com.davils.kredis.scripting.Script

internal object QueueScripts {
    val acknowledge: Script<Boolean> = Script(
        source = Lua.source(
            "local acknowledged = redis.call('XACK', KEYS[1], ARGV[1], ARGV[2])",
            "if acknowledged == 1 then",
            "  redis.call('XDEL', KEYS[1], ARGV[2])",
            "end",
            "return acknowledged",
        ),
        decoder = Decoders.boolean,
    )

    val bury: Script<Boolean> = Script(
        source = Lua.source(
            "local entries = redis.call('XRANGE', KEYS[1], ARGV[2], ARGV[2])",
            "local fields = {'origin', ARGV[2], 'deliveries', ARGV[3], 'reason', ARGV[4]}",
            "if #entries > 0 then",
            "  for _, value in ipairs(entries[1][2]) do",
            "    table.insert(fields, value)",
            "  end",
            "end",
            "local acknowledged = redis.call('XACK', KEYS[1], ARGV[1], ARGV[2])",
            "if acknowledged == 1 then",
            "  redis.call('XADD', KEYS[2], '*', unpack(fields))",
            "  redis.call('XDEL', KEYS[1], ARGV[2])",
            "end",
            "return acknowledged",
        ),
        decoder = Decoders.boolean,
    )
}
