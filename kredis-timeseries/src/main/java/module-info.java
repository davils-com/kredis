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

/**
 * The time series of Redis for Kredis: series, samples, ranges, compaction rules and label filters, with every label
 * checked so that no input changes the structure of a command.
 */
@SuppressWarnings({"module", "requires-automatic", "requires-transitive-automatic"})
module com.davils.kredis.timeseries {
    requires transitive com.davils.kredis.core;

    exports com.davils.kredis.timeseries;
    exports com.davils.kredis.timeseries.filter;
    exports com.davils.kredis.timeseries.model;
    exports com.davils.kredis.timeseries.option;
}
