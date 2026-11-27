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
 * Binds the clients and subscriptions of Kredis to the coordinated shutdown of Knot.
 */
@SuppressWarnings({"module", "requires-automatic", "requires-transitive-automatic"})
module com.davils.kredis.shutdown {
    requires transitive com.davils.kredis.core;
    requires static com.davils.kredis.pubsub;
    requires static com.davils.kredis.cluster;
    requires static com.davils.kredis.sentinel;
    requires transitive com.davils.knot.shutdown;

    exports com.davils.kredis.shutdown;
}
