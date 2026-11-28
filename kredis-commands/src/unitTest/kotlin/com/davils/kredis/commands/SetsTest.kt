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
import com.davils.kredis.commands.fixture.NIL
import com.davils.kredis.commands.fixture.ONE
import com.davils.kredis.commands.fixture.Recorded
import com.davils.kredis.commands.fixture.TWO
import com.davils.kredis.commands.fixture.VALUE_X
import com.davils.kredis.commands.fixture.X
import com.davils.kredis.commands.fixture.ZERO
import com.davils.kredis.commands.fixture.bulk
import com.davils.kredis.commands.fixture.elements
import com.davils.kredis.commands.fixture.integer
import com.davils.kredis.commands.fixture.recorded
import com.davils.kredis.commands.fixture.success
import com.davils.kredis.core.command.Safety
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

class SetsTest : FunSpec({
    context("members") {
        test("adds, removes and checks members") {
            recorded(Sets.add(KEY_A, listOf(VALUE_X)), integer(1)) shouldBe Recorded(listOf("SADD", A, X), success(1L))
            recorded(Sets.remove(KEY_A, listOf(VALUE_X)), integer(1)).words shouldBe listOf("SREM", A, X)
            recorded(Sets.members(KEY_A), elements(bulk(X))).result shouldBe success(listOf(VALUE_X))
            recorded(Sets.isMember(KEY_A, VALUE_X), integer(1)).result shouldBe success(true)
            recorded(Sets.areMembers(KEY_A, listOf(VALUE_X)), elements(integer(0))).result shouldBe
                success(listOf(false))
            recorded(Sets.size(KEY_A), integer(1)).words shouldBe listOf("SCARD", A)
        }

        test("pops, samples and moves members") {
            recorded(Sets.pop(KEY_A), elements(bulk(X))).words shouldBe listOf("SPOP", A, ONE)
            recorded(Sets.random(KEY_A), NIL).result shouldBe success(emptyList())
            recorded(
                Sets.move(source = KEY_A, target = KEY_B, member = VALUE_X),
                integer(1),
            ).words shouldBe listOf("SMOVE", A, B, X)
        }
    }

    context("algebra") {
        test("combines sets and stores the result") {
            val keys = listOf(KEY_A, KEY_B)

            recorded(Sets.intersect(keys), elements()).words shouldBe listOf("SINTER", A, B)
            recorded(Sets.union(keys), elements()).words shouldBe listOf("SUNION", A, B)
            recorded(Sets.difference(keys), elements()).words shouldBe listOf("SDIFF", A, B)
            recorded(Sets.intersectInto(KEY_A, keys), integer(1)).words shouldBe listOf("SINTERSTORE", A, A, B)
            recorded(Sets.unionInto(KEY_A, keys), integer(1)).words shouldBe listOf("SUNIONSTORE", A, A, B)
            recorded(Sets.differenceInto(KEY_A, keys), integer(1)).words shouldBe listOf("SDIFFSTORE", A, A, B)
            recorded(Sets.intersectionSize(keys), integer(1)).words shouldBe
                listOf("SINTERCARD", TWO, A, B, "LIMIT", ZERO)
        }

        test("refuses to retry a difference that subtracts its own target") {
            Sets.differenceInto(KEY_A, listOf(KEY_B, KEY_A)).safety shouldBe Safety.Unsafe
            Sets.differenceInto(KEY_A, listOf(KEY_A, KEY_B)).safety shouldBe Safety.Idempotent
            Sets.differenceInto(KEY_A, listOf(KEY_B)).safety shouldBe Safety.Idempotent
            Sets.intersectInto(KEY_A, listOf(KEY_A, KEY_B)).safety shouldBe Safety.Idempotent
            Sets.unionInto(KEY_A, listOf(KEY_B, KEY_A)).safety shouldBe Safety.Idempotent
        }
    }
})
