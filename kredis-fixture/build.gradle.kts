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
    id("kredis.fixture")
}

kreate {
    project {
        description = "The test harness of Kredis: a recording fake of the commands for the unit tests, and Redis, " +
            "TLS, replicas, Cluster and Sentinel through Testcontainers with certificates issued in memory for the " +
            "integration tests. It is never published."
    }
}

dependencies {
    api(project(":kredis-core"))
    api(libs.kore.kheck)
    api(libs.krypt.authority)
    api(libs.krypt.keystore)
    api(libs.krypt.x509)
    api(libs.testcontainers)
    api(libs.kotlinx.coroutines.core)
}
