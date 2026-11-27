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

package com.davils.kredis.core.internal.protocol

import com.davils.kredis.core.command.Command
import kotlinx.io.bytestring.ByteString
import kotlinx.io.bytestring.encodeToByteString

internal data class Frame(val words: List<Word>) {
    companion object {
        fun of(command: Command<*>): Frame = Frame(command.words.map(Word::Plain))

        fun of(vararg words: String): Frame = Frame(words.map { word -> Word.Plain(word.encodeToByteString()) })

        fun ofBytes(words: List<ByteString>): Frame = Frame(words.map(Word::Plain))
    }
}
