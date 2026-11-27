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

package com.davils.kredis.timeseries.filter

/**
 * The series whose label of this name equals [value].
 *
 * @receiver the name of the label.
 * @param value the value.
 * @return the filter; it is checked when a command is built from it.
 * @since 1.0.0
 */
public infix fun String.equalTo(value: String): SeriesFilter = SeriesFilter.Equal(this, value)

/**
 * The series whose label of this name differs from [value] or is missing.
 *
 * @receiver the name of the label.
 * @param value the value.
 * @return the filter; it is checked when a command is built from it.
 * @since 1.0.0
 */
public infix fun String.notEqualTo(value: String): SeriesFilter = SeriesFilter.NotEqual(this, value)

/**
 * The series whose label of this name equals one of [values].
 *
 * @receiver the name of the label.
 * @param values the values, 1 to `Limits.MAX_FILTER_VALUES`.
 * @return the filter; it is checked when a command is built from it.
 * @since 1.0.0
 */
public infix fun String.among(values: List<String>): SeriesFilter = SeriesFilter.Among(this, values)

/**
 * The series whose label of this name equals none of [values] or is missing.
 *
 * @receiver the name of the label.
 * @param values the values, 1 to `Limits.MAX_FILTER_VALUES`.
 * @return the filter; it is checked when a command is built from it.
 * @since 1.0.0
 */
public infix fun String.notAmong(values: List<String>): SeriesFilter = SeriesFilter.NotAmong(this, values)

/**
 * The series that have the label [label].
 *
 * @param label the name of the label.
 * @return the filter; it is checked when a command is built from it.
 * @since 1.0.0
 */
public fun present(label: String): SeriesFilter = SeriesFilter.Present(label)

/**
 * The series that lack the label [label].
 *
 * @param label the name of the label.
 * @return the filter; it is checked when a command is built from it.
 * @since 1.0.0
 */
public fun absent(label: String): SeriesFilter = SeriesFilter.Absent(label)
