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
        description = "Binds the clients, clusters, sentinels, subscriptions and consumers of Kredis to the " +
            "coordinated shutdown of Knot: subscriptions and consumers stop first, a client lets its calls finish " +
            "and closes its connections last."
    }
}

dependencies {
    api(project(":kredis-core"))
    api(libs.knot.shutdown)
    compileOnly(project(":kredis-pubsub"))
    compileOnly(project(":kredis-cluster"))
    compileOnly(project(":kredis-sentinel"))
}

val testConfigurations: Set<String> = setOf("unitTestImplementation", "integrationTestImplementation")

configurations.matching { configuration -> configuration.name in testConfigurations }.configureEach {
    dependencies.add(project.dependencies.project(mapOf("path" to ":kredis-fixture")))
    dependencies.add(project.dependencies.create(libs.kotlinx.coroutines.test.get()))
    dependencies.add(project.dependencies.project(mapOf("path" to ":kredis-pubsub")))
    dependencies.add(project.dependencies.project(mapOf("path" to ":kredis-cluster")))
    dependencies.add(project.dependencies.project(mapOf("path" to ":kredis-sentinel")))
}
