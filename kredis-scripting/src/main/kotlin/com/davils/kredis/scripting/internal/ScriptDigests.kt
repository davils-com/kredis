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

package com.davils.kredis.scripting.internal

import com.davils.krypt.core.LegacyCryptography
import com.davils.krypt.core.algorithm.DigestAlgorithm
import com.davils.krypt.core.encoding.Hex
import com.davils.krypt.core.environment
import com.davils.krypt.core.policy.AlgorithmUse
import com.davils.krypt.core.policy.cryptoPolicy
import com.davils.krypt.primitive.Crypto
import kotlinx.io.bytestring.encodeToByteString

internal object ScriptDigests {
    @OptIn(LegacyCryptography::class)
    suspend fun sha1Of(source: String): String {
        val crypto = Crypto(environment { policy = cryptoPolicy { acceptLegacy(DigestAlgorithm.Sha1) } })
        val digest = crypto.digests.digest(
            data = source.encodeToByteString(),
            algorithm = DigestAlgorithm.Sha1,
            use = AlgorithmUse.Verify,
        )
        return Hex.encode(digest)
    }
}
