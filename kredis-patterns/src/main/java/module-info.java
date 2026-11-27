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
 * Distributed patterns on Redis for Kredis: locks with fencing tokens and a renewing watchdog, leader election, rate
 * limiters as Lua scripts, an idempotency store and a work queue on streams.
 */
@SuppressWarnings({"module", "requires-automatic", "requires-transitive-automatic"})
module com.davils.kredis.patterns {
    requires transitive kotlin.stdlib;
    requires transitive kotlinx.coroutines.core;
    requires transitive com.davils.kore.core;
    requires transitive com.davils.kredis.core;
    requires transitive com.davils.kredis.commands;
    requires transitive com.davils.kredis.scripting;
    requires transitive com.davils.kredis.pubsub;

    exports com.davils.kredis.patterns;
    exports com.davils.kredis.patterns.idempotency;
    exports com.davils.kredis.patterns.lock;
    exports com.davils.kredis.patterns.queue;
    exports com.davils.kredis.patterns.ratelimit;
}
