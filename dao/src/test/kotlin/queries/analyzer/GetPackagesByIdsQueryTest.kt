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

package org.eclipse.apoapsis.ortserver.dao.queries.analyzer

import io.kotest.core.spec.style.WordSpec
import io.kotest.matchers.maps.beEmpty
import io.kotest.matchers.maps.containExactly
import io.kotest.matchers.should

import kotlin.time.Instant

import org.eclipse.apoapsis.ortserver.dao.repositories.analyzerrun.PackageDao
import org.eclipse.apoapsis.ortserver.dao.repositories.analyzerrun.PackagesTable
import org.eclipse.apoapsis.ortserver.dao.tables.shared.IdentifiersTable
import org.eclipse.apoapsis.ortserver.dao.test.DatabaseTestExtension
import org.eclipse.apoapsis.ortserver.dao.test.Fixtures
import org.eclipse.apoapsis.ortserver.dao.transaction
import org.eclipse.apoapsis.ortserver.model.SourceCodeOrigin
import org.eclipse.apoapsis.ortserver.model.runs.Identifier
import org.eclipse.apoapsis.ortserver.model.runs.ProcessedDeclaredLicense
import org.eclipse.apoapsis.ortserver.utils.test.Integration

import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.select

class GetPackagesByIdsQueryTest : WordSpec({
    tags(Integration)

    val dbExtension = extension(DatabaseTestExtension())

    lateinit var db: Database
    lateinit var fixtures: Fixtures

    beforeEach {
        db = dbExtension.db
        fixtures = dbExtension.fixtures
    }

    /** Return the ID of the package with the given [identifier]. */
    suspend fun packageIdOf(identifier: Identifier): Long =
        db.transaction {
            PackagesTable.innerJoin(IdentifiersTable)
                .select(PackagesTable.id)
                .where { IdentifiersTable.name eq identifier.name }
                .single()[PackagesTable.id].value
        }

    "execute" should {
        "return the packages with the given IDs" {
            val pkg1 = fixtures.generatePackage(
                Identifier("Maven", "com.example", "pkg1", "1.0"),
                authors = setOf("Author 1", "Author 2"),
                declaredLicenses = setOf("Apache-2.0", "LicenseRef-custom", "MIT"),
                processedDeclaredLicense = ProcessedDeclaredLicense(
                    spdxExpression = "Apache-2.0 AND MIT",
                    mappedLicenses = mapOf("MIT" to "MIT"),
                    unmappedLicenses = setOf("LicenseRef-custom")
                )
            ).copy(
                cpe = "cpe:2.3:a:example:pkg1:1.0",
                concludedLicense = "Apache-2.0",
                publishedAt = Instant.parse("2026-01-02T03:04:05Z"),
                sourceCodeOrigins = listOf(SourceCodeOrigin.ARTIFACT, SourceCodeOrigin.VCS),
                labels = mapOf("key" to "value")
            )
            val pkg2 = fixtures.generatePackage(Identifier("NPM", "", "pkg2", "2.0"))
            val pkg3 = fixtures.generatePackage(Identifier("NPM", "", "pkg3", "3.0"))

            fixtures.createAnalyzerRun(packages = setOf(pkg1, pkg2, pkg3))

            val pkg1Id = packageIdOf(pkg1.identifier)
            val pkg2Id = packageIdOf(pkg2.identifier)

            val packages = db.transaction { GetPackagesByIdsQuery(listOf(pkg1Id, pkg2Id)).execute() }

            packages should containExactly(pkg1Id to pkg1, pkg2Id to pkg2)
        }

        "return the same packages as the DAO" {
            val pkg = fixtures.generatePackage(
                Identifier("Maven", "com.example", "pkg", "1.0"),
                authors = setOf("Author"),
                declaredLicenses = setOf("MIT")
            )

            fixtures.createAnalyzerRun(packages = setOf(pkg))

            val pkgId = packageIdOf(pkg.identifier)

            val packages = db.transaction { GetPackagesByIdsQuery(listOf(pkgId)).execute() }
            val daoPackage = db.transaction { PackageDao[pkgId].mapToModel() }

            packages should containExactly(pkgId to daoPackage)
        }

        "return an empty map for no IDs" {
            val packages = db.transaction { GetPackagesByIdsQuery(emptyList()).execute() }

            packages should beEmpty()
        }
    }
})
