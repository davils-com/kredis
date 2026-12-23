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
 * The Redis client of Kredis: its own RESP2 and RESP3 protocol over a non-blocking socket with TLS through krypt,
 * coroutine-native commands with typed failures, pipelines, transactions, pools, replicas, client-side caching,
 * resilience through kontinuity, telemetry through kollect, logging through kore-kheck and failure handling and
 * coordinated shutdown through Knot.
 */
@SuppressWarnings({"module", "requires-automatic", "requires-transitive-automatic"})
module com.davils.kredis.core {
    requires transitive kotlin.stdlib;
    requires transitive kotlinx.coroutines.core;
    requires transitive kotlinx.io.core;
    requires transitive kotlinx.io.bytestring;
    requires transitive com.davils.kore.core;
    requires transitive com.davils.kore.kheck;
    requires transitive com.davils.knot.failure;
    requires transitive com.davils.knot.shutdown;
    requires transitive com.davils.krypt.core;
    requires transitive com.davils.krypt.keystore;
    requires transitive com.davils.krypt.x509;
    requires transitive com.davils.krypt.tls;
    requires transitive com.davils.kontinuity.core;
    requires transitive com.davils.kontinuity.retry;
    requires transitive com.davils.kontinuity.circuitbreaker;
    requires transitive com.davils.kontinuity.bulkhead;
    requires transitive com.davils.kontinuity.ratelimiter;
    requires transitive com.davils.kontinuity.timelimiter;
    requires transitive com.davils.konnect.core;
    requires transitive com.davils.konnect.internetprotocol;
    requires transitive com.davils.kollect.core;
    requires transitive com.davils.konfetti.core;

    exports com.davils.kredis.core;
    exports com.davils.kredis.core.codec;
    exports com.davils.kredis.core.command;
    exports com.davils.kredis.core.connection;
    exports com.davils.kredis.core.credentials;
    exports com.davils.kredis.core.endpoint;
    exports com.davils.kredis.core.execution;
    exports com.davils.kredis.core.failure;
    exports com.davils.kredis.core.pool;
    exports com.davils.kredis.core.replica;
    exports com.davils.kredis.core.reply;
    exports com.davils.kredis.core.resilience;
    exports com.davils.kredis.core.telemetry;
    exports com.davils.kredis.core.tls;
    exports com.davils.kredis.core.tracking;
}
