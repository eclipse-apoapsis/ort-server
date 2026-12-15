/*
 * Copyright (C) 2026 The ORT Server Authors (See <https://github.com/eclipse-apoapsis/ort-server/blob/main/NOTICE>)
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 * SPDX-License-Identifier: Apache-2.0
 * License-Filename: LICENSE
 */
package org.eclipse.apoapsis.ortserver.services.ortrun

import io.kotest.core.spec.style.WordSpec
import io.kotest.matchers.shouldBe

class LicenseExpressionsTest : WordSpec({
    "getSingleLicenses" should {
        "return a single license for itself" {
            getSingleLicenses(listOf("MIT")) shouldBe mapOf("MIT" to setOf("MIT"))
        }

        "return the single licenses of compound expressions" {
            val expressions = listOf("Apache-2.0 OR MIT", "(BSD-3-Clause OR MIT) AND LicenseRef-custom")

            getSingleLicenses(expressions) shouldBe mapOf(
                "Apache-2.0 OR MIT" to setOf("Apache-2.0", "MIT"),
                "(BSD-3-Clause OR MIT) AND LicenseRef-custom" to setOf("BSD-3-Clause", "MIT", "LicenseRef-custom")
            )
        }

        "keep a license with an exception as a single license" {
            getSingleLicenses(listOf("GPL-2.0-only WITH Classpath-exception-2.0 OR MIT")) shouldBe mapOf(
                "GPL-2.0-only WITH Classpath-exception-2.0 OR MIT" to
                    setOf("GPL-2.0-only WITH Classpath-exception-2.0", "MIT")
            )
        }

        "not return NONE and NOASSERTION as licenses" {
            getSingleLicenses(listOf("NONE", "NOASSERTION", "MIT AND NOASSERTION")) shouldBe mapOf(
                "NONE" to emptySet(),
                "NOASSERTION" to emptySet(),
                "MIT AND NOASSERTION" to setOf("MIT")
            )
        }

        "return each expression once" {
            getSingleLicenses(listOf("MIT", "MIT")) shouldBe mapOf("MIT" to setOf("MIT"))
        }
    }
})
