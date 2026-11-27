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

package com.davils.kredis.commands

import com.davils.kredis.commands.fixture.A
import com.davils.kredis.commands.fixture.B
import com.davils.kredis.commands.fixture.KEY_A
import com.davils.kredis.commands.fixture.KEY_B
import com.davils.kredis.commands.fixture.Recorded
import com.davils.kredis.commands.fixture.VALUE_X
import com.davils.kredis.commands.fixture.X
import com.davils.kredis.commands.fixture.integer
import com.davils.kredis.commands.fixture.recorded
import com.davils.kredis.commands.fixture.success
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

class HyperLogLogsTest : FunSpec({
    context("estimates") {
        test("adds, counts and merges") {
            recorded(HyperLogLogs.add(KEY_A, listOf(VALUE_X)), integer(1)) shouldBe
                Recorded(listOf("PFADD", A, X), success(true))
            recorded(HyperLogLogs.count(listOf(KEY_A, KEY_B)), integer(1)) shouldBe
                Recorded(listOf("PFCOUNT", A, B), success(1L))
            recorded(HyperLogLogs.merge(KEY_A, listOf(KEY_B))).words shouldBe listOf("PFMERGE", A, B)
        }
    }
})
