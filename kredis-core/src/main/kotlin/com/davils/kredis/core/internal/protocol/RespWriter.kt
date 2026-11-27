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

import com.davils.krypt.core.SecretBytes
import kotlinx.io.Buffer
import kotlinx.io.write
import kotlinx.io.writeString

internal object RespWriter {
    fun write(frame: Frame, sink: Buffer) {
        sink.writeString("${RespMarkers.ARRAY}${frame.words.size}${RespMarkers.CRLF}")
        frame.words.forEach { word -> written(word, sink) }
    }

    fun writeAll(frames: List<Frame>): Buffer {
        val sink = Buffer()
        frames.forEach { frame -> write(frame, sink) }
        return sink
    }

    private fun secretOf(secret: SecretBytes, sink: Buffer) {
        sink.writeString("${RespMarkers.BULK}${secret.size}${RespMarkers.CRLF}")
        secret.reveal { bytes -> sink.write(bytes) }
    }

    private fun written(word: Word, sink: Buffer) {
        when (word) {
            is Word.Plain -> {
                sink.writeString("${RespMarkers.BULK}${word.bytes.size}${RespMarkers.CRLF}")
                sink.write(word.bytes)
            }

            is Word.Secret -> {
                word.text.utf8().use { secret -> secretOf(secret, sink) }
            }
        }
        sink.writeString(RespMarkers.CRLF)
    }
}
