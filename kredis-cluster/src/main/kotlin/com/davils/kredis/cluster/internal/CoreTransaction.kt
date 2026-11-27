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

package com.davils.kredis.cluster.internal

import com.davils.kore.core.outcome.Outcome
import com.davils.kredis.cluster.execution.Batched
import com.davils.kredis.core.command.Command
import com.davils.kredis.core.command.Key
import com.davils.kredis.core.execution.Transaction
import com.davils.kredis.core.execution.TransactionResult
import com.davils.kredis.core.failure.ClientFailure

internal class CoreTransaction(private val transaction: Transaction) : TransactionScope {
    override suspend fun <R> execute(command: Command<R>): Outcome<R, ClientFailure> = transaction.execute(command)

    override suspend fun watch(keys: Collection<Key>): Outcome<Unit, ClientFailure> = transaction.watch(keys)

    override suspend fun commit(entries: List<Batched<*>>): TransactionResult<Unit> {
        var settlers: List<() -> Unit> = emptyList()
        val result = transaction.commit { settlers = entries.map { entry -> entry.queuedIn(this) } }
        settlers.forEach { settle -> settle() }
        return when (result) {
            is TransactionResult.Committed -> TransactionResult.Committed(Unit)
            TransactionResult.Aborted -> TransactionResult.Aborted
            is TransactionResult.Failed -> result
        }
    }
}
