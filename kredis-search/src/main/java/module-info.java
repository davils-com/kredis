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
 * The search of Redis for Kredis: indexes, queries, aggregations, cursors, aliases, dictionaries, suggestions, synonyms
 * and spelling, with every text of a query escaped and every input checked against limits.
 */
@SuppressWarnings({"module", "requires-automatic", "requires-transitive-automatic"})
module com.davils.kredis.search {
    requires transitive com.davils.kredis.core;

    exports com.davils.kredis.search;
    exports com.davils.kredis.search.aggregate;
    exports com.davils.kredis.search.index;
    exports com.davils.kredis.search.index.vector;
    exports com.davils.kredis.search.query;
    exports com.davils.kredis.search.result;
}
