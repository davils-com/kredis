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
        description = "Distributed patterns on Redis: locks with fencing tokens and a renewing watchdog, leader " +
            "election, rate limiters as Lua scripts, an idempotency store and a work queue on streams with a " +
            "consumer group, redelivery and dead letters."
    }
}

dependencies {
    api(project(":kredis-core"))
    api(project(":kredis-commands"))
    api(project(":kredis-scripting"))
    api(project(":kredis-pubsub"))
}

val testConfigurations: Set<String> = setOf("unitTestImplementation", "integrationTestImplementation")

configurations.matching { configuration -> configuration.name in testConfigurations }.configureEach {
    dependencies.add(project.dependencies.project(mapOf("path" to ":kredis-fixture")))
    dependencies.add(project.dependencies.create(libs.kotlinx.coroutines.test.get()))
    dependencies.add(project.dependencies.create(libs.konfetti.testing.get()))
}
