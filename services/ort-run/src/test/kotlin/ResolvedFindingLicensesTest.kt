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

import org.eclipse.apoapsis.ortserver.dao.queries.ortrun.ResolvedFileFindings
import org.eclipse.apoapsis.ortserver.model.runs.Identifier
import org.eclipse.apoapsis.ortserver.model.runs.ResolvedFinding
import org.eclipse.apoapsis.ortserver.model.runs.ResolvedFindingConfigurations
import org.eclipse.apoapsis.ortserver.model.runs.ResolvedLicenseCategory
import org.eclipse.apoapsis.ortserver.model.runs.ResolvedLicenseClassifications
import org.eclipse.apoapsis.ortserver.model.runs.repository.LicenseFindingCuration
import org.eclipse.apoapsis.ortserver.model.runs.repository.LicenseFindingCurationReason
import org.eclipse.apoapsis.ortserver.model.runs.scanner.LicenseFinding
import org.eclipse.apoapsis.ortserver.model.runs.scanner.TextLocation

import org.ossreviewtoolkit.model.licenses.LicenseCategorization
import org.ossreviewtoolkit.model.licenses.LicenseCategory
import org.ossreviewtoolkit.model.licenses.LicenseClassifications
import org.ossreviewtoolkit.utils.spdxexpression.SpdxSingleLicenseExpression

class ResolvedFindingLicensesTest : WordSpec({
    "resolveLicenseClassifications" should {
        "return the categories assigned to the licenses" {
            resolveLicenseClassifications(licenseClassifications, listOf("MIT", "GPL-2.0-only")) shouldBe
                ResolvedLicenseClassifications(
                    categories = setOf(permissive, copyleft, notice),
                    categorizations = mapOf(
                        "MIT" to setOf("permissive", "include-in-notice-file"),
                        "GPL-2.0-only" to setOf("copyleft")
                    )
                )
        }

        "not return categories that are not assigned to any of the licenses" {
            resolveLicenseClassifications(licenseClassifications, listOf("GPL-2.0-only", "GPL-2.0-only")) shouldBe
                ResolvedLicenseClassifications(
                    categories = setOf(copyleft),
                    categorizations = mapOf("GPL-2.0-only" to setOf("copyleft"))
                )
        }

        "not return licenses without a categorization or without categories" {
            resolveLicenseClassifications(licenseClassifications, listOf("BSD-3-Clause", "LicenseRef-empty")) shouldBe
                ResolvedLicenseClassifications()
        }

        "only categorize a license with an exception if it is categorized with this exception" {
            val licenses = listOf(
                "GPL-2.0-only WITH Classpath-exception-2.0",
                "GPL-2.0-only WITH GCC-exception-2.0"
            )

            resolveLicenseClassifications(licenseClassifications, licenses) shouldBe
                ResolvedLicenseClassifications(
                    categories = setOf(permissive),
                    categorizations = mapOf("GPL-2.0-only WITH Classpath-exception-2.0" to setOf("permissive"))
                )
        }

        "return nothing for empty license classifications" {
            resolveLicenseClassifications(LicenseClassifications(), listOf("MIT")) shouldBe
                ResolvedLicenseClassifications()
        }
    }

    "resolveFindingLicenses" should {
        "return the licenses of the findings and of the applied curations with their classifications" {
            val identifier = Identifier("Maven", "com.example", "package", "1.0")
            val files = listOf(
                ResolvedFileFindings(
                    identifier = identifier,
                    path = "LICENSE",
                    licenseFindings = mapOf(
                        1L to LicenseFinding("BSD-3-Clause OR MIT", TextLocation("LICENSE", 1, 2), 100f),
                        2L to LicenseFinding("BSD-3-Clause", TextLocation("LICENSE", 3, 4), 100f)
                    ),
                    copyrightFindings = emptyMap()
                )
            )
            val configurations = listOf(
                ResolvedFindingConfigurations(
                    identifier = identifier,
                    licenseFindingCurations = mapOf(
                        ResolvedFinding("LICENSE", 1) to curation("GPL-2.0-only"),
                        ResolvedFinding("LICENSE", 2) to curation("NONE")
                    )
                )
            )

            resolveFindingLicenses(licenseClassifications, files, configurations) shouldBe ResolvedFindingLicenses(
                licensesByExpression = mapOf(
                    "BSD-3-Clause OR MIT" to setOf("BSD-3-Clause", "MIT"),
                    "BSD-3-Clause" to setOf("BSD-3-Clause"),
                    "GPL-2.0-only" to setOf("GPL-2.0-only"),
                    "NONE" to emptySet()
                ),
                classifications = ResolvedLicenseClassifications(
                    categories = setOf(permissive, copyleft, notice),
                    categorizations = mapOf(
                        "MIT" to setOf("permissive", "include-in-notice-file"),
                        "GPL-2.0-only" to setOf("copyleft")
                    )
                )
            )
        }
    }
})

private val permissive = ResolvedLicenseCategory("permissive", "Licenses with permissive terms.")
private val copyleft = ResolvedLicenseCategory("copyleft")
private val notice = ResolvedLicenseCategory("include-in-notice-file")

private val licenseClassifications = LicenseClassifications(
    categories = listOf(
        LicenseCategory("permissive", "Licenses with permissive terms."),
        LicenseCategory("copyleft"),
        LicenseCategory("include-in-notice-file"),
        LicenseCategory("unused")
    ),
    categorizations = listOf(
        categorization("MIT", "permissive", "include-in-notice-file"),
        categorization("GPL-2.0-only", "copyleft"),
        categorization("GPL-2.0-only WITH Classpath-exception-2.0", "permissive"),
        categorization("LicenseRef-empty")
    )
)

private fun categorization(license: String, vararg categories: String) =
    LicenseCategorization(SpdxSingleLicenseExpression.parse(license), categories.toSet())

private fun curation(concludedLicense: String) =
    LicenseFindingCuration(
        path = "LICENSE",
        concludedLicense = concludedLicense,
        reason = LicenseFindingCurationReason.INCORRECT
    )
