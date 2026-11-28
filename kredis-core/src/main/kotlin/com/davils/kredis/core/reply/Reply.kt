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

package com.davils.kredis.core.reply

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableList
import com.davils.kore.core.text.SafeText
import com.davils.kredis.core.failure.ErrorCode
import kotlinx.io.bytestring.ByteString

/**
 * A reply of the server in the types of RESP3; a RESP2 server answers with the subset RESP2 knows. A reply is
 * immutable, and its `toString` never shows its content.
 *
 * @since 1.0.0
 */
public sealed interface Reply {
    /**
     * A simple string, such as `OK`.
     *
     * @property text the text.
     * @since 1.0.0
     */
    public class Status(public val text: String) : Reply {
        override fun equals(other: Any?): Boolean = other is Status && other.text == text

        override fun hashCode(): Int = text.hashCode()

        override fun toString(): String = "Status(${text.length} characters)"
    }

    /**
     * An error, simple or bulk.
     *
     * @property text the text, which starts with the code.
     * @since 1.0.0
     */
    public class Error(public val text: String) : Reply {
        /**
         * The code the text starts with.
         *
         * @since 1.0.0
         */
        public val code: ErrorCode get() = ErrorCode.of(text)

        override fun equals(other: Any?): Boolean = other is Error && other.text == text

        override fun hashCode(): Int = text.hashCode()

        override fun toString(): String = "Error(code=$code)"
    }

    /**
     * A signed 64-bit integer.
     *
     * @property value the value.
     * @since 1.0.0
     */
    public class Integer(public val value: Long) : Reply {
        override fun equals(other: Any?): Boolean = other is Integer && other.value == value

        override fun hashCode(): Int = value.hashCode()

        override fun toString(): String = "Integer"
    }

    /**
     * A binary-safe string.
     *
     * @property value the bytes.
     * @since 1.0.0
     */
    public class Bulk(public val value: ByteString) : Reply {
        override fun equals(other: Any?): Boolean = other is Bulk && other.value == value

        override fun hashCode(): Int = value.hashCode()

        override fun toString(): String = "Bulk(${value.size} bytes)"
    }

    /**
     * A string with a format of three letters, such as `txt` or `mkd`.
     *
     * @property format the format.
     * @property text the text.
     * @since 1.0.0
     */
    public class Verbatim(public val format: String, public val text: String) : Reply {
        override fun equals(other: Any?): Boolean = other is Verbatim && other.format == format && other.text == text

        override fun hashCode(): Int = format.hashCode() * HASH_FACTOR + text.hashCode()

        override fun toString(): String = "Verbatim(format=${SafeText.text(format)}, ${text.length} characters)"
    }

    /**
     * The absence of a value: the null of RESP3 and the null bulk string and null array of RESP2.
     *
     * @since 1.0.0
     */
    public object Nil : Reply {
        override fun toString(): String = "Nil"
    }

    /**
     * A boolean.
     *
     * @property isTrue the value.
     * @since 1.0.0
     */
    public class Bool(public val isTrue: Boolean) : Reply {
        override fun equals(other: Any?): Boolean = other is Bool && other.isTrue == isTrue

        override fun hashCode(): Int = isTrue.hashCode()

        override fun toString(): String = "Bool"
    }

    /**
     * A double, infinities and NaN included.
     *
     * @property value the value.
     * @since 1.0.0
     */
    public class Decimal(public val value: Double) : Reply {
        override fun equals(other: Any?): Boolean = other is Decimal && other.value.equals(value)

        override fun hashCode(): Int = value.hashCode()

        override fun toString(): String = "Decimal"
    }

    /**
     * An integer of any size, in decimal digits with an optional minus sign.
     *
     * @property digits the digits.
     * @since 1.0.0
     */
    public class BigNumber(public val digits: String) : Reply {
        override fun equals(other: Any?): Boolean = other is BigNumber && other.digits == digits

        override fun hashCode(): Int = digits.hashCode()

        override fun toString(): String = "BigNumber(${digits.length} digits)"
    }

    /**
     * An array.
     *
     * @param items the elements, in order.
     * @since 1.0.0
     */
    public class Elements(items: List<Reply>) : Reply {
        /**
         * The elements, in order.
         *
         * @since 1.0.0
         */
        public val items: List<Reply> = items.immutableList()

        override fun equals(other: Any?): Boolean = other is Elements && other.items == items

        override fun hashCode(): Int = items.hashCode()

        override fun toString(): String = "Elements(${items.size})"
    }

    /**
     * A set.
     *
     * @param items the members, in the order the server sent them.
     * @since 1.0.0
     */
    public class Members(items: List<Reply>) : Reply {
        /**
         * The members, in the order the server sent them.
         *
         * @since 1.0.0
         */
        public val items: List<Reply> = items.immutableList()

        override fun equals(other: Any?): Boolean = other is Members && other.items == items

        override fun hashCode(): Int = items.hashCode()

        override fun toString(): String = "Members(${items.size})"
    }

    /**
     * A map.
     *
     * @param items the entries, in the order the server sent them.
     * @since 1.0.0
     */
    public class Entries(items: List<ReplyEntry>) : Reply {
        /**
         * The entries, in the order the server sent them.
         *
         * @since 1.0.0
         */
        public val items: List<ReplyEntry> = items.immutableList()

        override fun equals(other: Any?): Boolean = other is Entries && other.items == items

        override fun hashCode(): Int = items.hashCode()

        override fun toString(): String = "Entries(${items.size})"
    }

    /**
     * A push message the server sent on its own, such as a message of Pub/Sub or an invalidation of client tracking.
     *
     * @param elements the elements; the first names the kind of the push.
     * @since 1.0.0
     */
    public class Push(elements: List<Reply>) : Reply {
        /**
         * The elements; the first names the kind of the push.
         *
         * @since 1.0.0
         */
        public val elements: List<Reply> = elements.immutableList()

        override fun equals(other: Any?): Boolean = other is Push && other.elements == elements

        override fun hashCode(): Int = elements.hashCode()

        override fun toString(): String = "Push(${elements.size})"
    }

    private companion object {
        private const val HASH_FACTOR: Int = 31
    }
}
