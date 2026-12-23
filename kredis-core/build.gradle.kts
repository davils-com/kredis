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

plugins {
    id("kredis.jvm-library")
}

kreate {
    project {
        description = "The Redis client of Kredis: its own RESP2 and RESP3 protocol over a non-blocking socket with " +
            "TLS through krypt, coroutine-native commands with typed failures, pipelines, transactions, pools, " +
            "replicas, client-side caching, resilience through kontinuity, telemetry through kollect, logging through " +
            "kore-kheck and failure handling and coordinated shutdown through Knot."
    }
}

dependencies {
    api(libs.kore.core)
    api(libs.kore.kheck)
    api(libs.knot.failure)
    api(libs.knot.shutdown)
    api(libs.krypt.core)
    api(libs.krypt.tls)
    api(libs.krypt.keystore)
    api(libs.krypt.x509)
    api(libs.kontinuity.core)
    api(libs.kontinuity.retry)
    api(libs.kontinuity.circuit.breaker)
    api(libs.kontinuity.bulkhead)
    api(libs.kontinuity.rate.limiter)
    api(libs.kontinuity.time.limiter)
    api(libs.konnect.core)
    api(libs.konnect.internet.protocol)
    api(libs.kollect.core)
    api(libs.konfetti.core)
    api(libs.kotlinx.coroutines.core)
    api(libs.kotlinx.io.core)
    api(libs.kotlinx.io.bytestring)
}

val testConfigurations: Set<String> = setOf("unitTestImplementation", "integrationTestImplementation")

configurations.matching { configuration -> configuration.name in testConfigurations }.configureEach {
    dependencies.add(project.dependencies.project(mapOf("path" to ":kredis-fixture")))
    dependencies.add(project.dependencies.create(libs.kotlinx.coroutines.test.get()))
    dependencies.add(project.dependencies.create(libs.konfetti.testing.get()))
}
