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

package com.davils.kredis.commands.list

import com.davils.kredis.commands.internal.ValueDecoders
import com.davils.kredis.commands.internal.then
import com.davils.kredis.core.reply.DecodeResult
import com.davils.kredis.core.reply.Decoder
import com.davils.kredis.core.reply.Decoders
import com.davils.kredis.core.reply.Reply

internal object ListDecoders {
    val popped: Decoder<Popped?> = Decoders.nullable(Decoder(::poppedOf))

    private fun poppedOf(reply: Reply): DecodeResult<Popped> {
        val parts = ValueDecoders.partsOf(reply, 2) ?: return Decoders.rejected("a key and a value", reply)
        return ValueDecoders.key.decode(parts[0]).then { key ->
            ValueDecoders.value.decode(parts[1]).then { value -> Decoders.decoded(Popped(key, value)) }
        }
    }
}
