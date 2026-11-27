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
 * The probabilistic structures of Redis for Kredis: Bloom and cuckoo filters, count-min sketches, top-k and t-digest,
 * with every input checked against limits.
 */
@SuppressWarnings({"module", "requires-automatic", "requires-transitive-automatic"})
module com.davils.kredis.probabilistic {
    requires transitive com.davils.kredis.core;

    exports com.davils.kredis.probabilistic;
    exports com.davils.kredis.probabilistic.bloom;
    exports com.davils.kredis.probabilistic.countmin;
    exports com.davils.kredis.probabilistic.cuckoo;
    exports com.davils.kredis.probabilistic.digest;
    exports com.davils.kredis.probabilistic.topk;
}
