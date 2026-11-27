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
 * The shared cache of Kredis: namespaces of typed values with expiry, tenants, single-flight loading and invalidation
 * in Redis, a near cache kept fresh by client tracking, and a backend in memory.
 */
@SuppressWarnings({"module", "requires-automatic", "requires-transitive-automatic"})
module com.davils.kredis.cache {
    requires transitive com.davils.kredis.core;
    requires transitive com.davils.kredis.serialization;
    requires transitive com.davils.kontinuity.cache;

    exports com.davils.kredis.cache;
}
