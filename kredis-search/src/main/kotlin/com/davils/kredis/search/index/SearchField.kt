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

package com.davils.kredis.search.index

import com.davils.kredis.search.index.vector.VectorAlgorithm
import com.davils.kredis.search.index.vector.VectorMetric
import com.davils.kredis.search.index.vector.VectorType

/**
 * A field of the schema of an index. A field is checked when the command that carries it is built: its path must not
 * be blank or longer than `Limits.MAX_PATH_LENGTH`, and its alias must be letters, digits and underscores, so that it
 * can be named in a query without escaping.
 *
 * @since 1.0.0
 */
public sealed class SearchField {
    /**
     * The name of the hash field or the JSON path the field reads.
     *
     * @since 1.0.0
     */
    public abstract val path: String

    /**
     * The name queries use for the field, or `null` to use [path].
     *
     * @since 1.0.0
     */
    public abstract val alias: String?

    /**
     * The name queries use for the field.
     *
     * @since 1.0.0
     */
    public val name: String get() = alias ?: path

    internal abstract val identity: List<Any?>

    final override fun equals(other: Any?): Boolean =
        other is SearchField && other.javaClass == javaClass && other.identity == identity

    final override fun hashCode(): Int = identity.hashCode()

    final override fun toString(): String = "${javaClass.simpleName}(name=$name)"

    /**
     * A field of full text.
     *
     * @property path the name of the hash field or the JSON path.
     * @property alias the name queries use, or `null`.
     * @property weight the weight of the field in the score, positive and finite.
     * @property isStemmed whether the words of the field are stemmed.
     * @property isSortable whether results can be sorted by the field.
     * @since 1.0.0
     */
    public class Text(
        override val path: String,
        override val alias: String? = null,
        public val weight: Double = DEFAULT_WEIGHT,
        public val isStemmed: Boolean = true,
        public val isSortable: Boolean = false,
    ) : SearchField() {
        override val identity: List<Any?> get() = listOf(path, alias, weight, isStemmed, isSortable)
    }

    /**
     * A numeric field.
     *
     * @property path the name of the hash field or the JSON path.
     * @property alias the name queries use, or `null`.
     * @property isSortable whether results can be sorted by the field.
     * @since 1.0.0
     */
    public class Numeric(
        override val path: String,
        override val alias: String? = null,
        public val isSortable: Boolean = false,
    ) : SearchField() {
        override val identity: List<Any?> get() = listOf(path, alias, isSortable)
    }

    /**
     * A field of tags.
     *
     * @property path the name of the hash field or the JSON path.
     * @property alias the name queries use, or `null`.
     * @property separator the character between two tags; not a blank or a control character.
     * @property isCaseSensitive whether tags keep their case.
     * @property isSortable whether results can be sorted by the field.
     * @since 1.0.0
     */
    public class Tag(
        override val path: String,
        override val alias: String? = null,
        public val separator: Char = DEFAULT_SEPARATOR,
        public val isCaseSensitive: Boolean = false,
        public val isSortable: Boolean = false,
    ) : SearchField() {
        override val identity: List<Any?> get() = listOf(path, alias, separator, isCaseSensitive, isSortable)
    }

    /**
     * A field of coordinates.
     *
     * @property path the name of the hash field or the JSON path.
     * @property alias the name queries use, or `null`.
     * @since 1.0.0
     */
    public class Geo(override val path: String, override val alias: String? = null) : SearchField() {
        override val identity: List<Any?> get() = listOf(path, alias)
    }

    /**
     * A field of vectors.
     *
     * @property path the name of the hash field or the JSON path.
     * @property alias the name queries use, or `null`.
     * @property dimensions the number of dimensions, from 1 to `Limits.MAX_DIMENSIONS`.
     * @property metric how the distance between two vectors is measured.
     * @property algorithm how the vectors are indexed.
     * @property type the type of a component.
     * @since 1.0.0
     */
    public class Vector(
        override val path: String,
        override val alias: String? = null,
        public val dimensions: Int,
        public val metric: VectorMetric = VectorMetric.Cosine,
        public val algorithm: VectorAlgorithm = VectorAlgorithm.Flat,
        public val type: VectorType = VectorType.Float32,
    ) : SearchField() {
        override val identity: List<Any?> get() = listOf(path, alias, dimensions, metric, algorithm, type)
    }

    /**
     * The defaults of the fields.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * The weight of a text field unless another is set.
         *
         * @since 1.0.0
         */
        public const val DEFAULT_WEIGHT: Double = 1.0

        /**
         * The separator of a tag field unless another is set.
         *
         * @since 1.0.0
         */
        public const val DEFAULT_SEPARATOR: Char = ','
    }
}
