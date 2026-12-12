/*
 * Copyright (C) 2022 The ORT Server Authors (See <https://github.com/eclipse-apoapsis/ort-server/blob/main/NOTICE>)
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

package org.eclipse.apoapsis.ortserver.dao.repositories.analyzerrun

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.collections.beEmpty
import io.kotest.matchers.collections.containExactlyInAnyOrder
import io.kotest.matchers.collections.shouldBeSingleton
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.should
import io.kotest.matchers.shouldBe

import kotlin.time.Clock
import kotlin.time.Duration.Companion.microseconds
import kotlin.time.Instant

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.withContext

import org.eclipse.apoapsis.ortserver.dao.repositories.ortrun.ResolvedPackagesTable
import org.eclipse.apoapsis.ortserver.dao.repositories.ortrun.ResolvedProjectsTable
import org.eclipse.apoapsis.ortserver.dao.test.DatabaseTestExtension
import org.eclipse.apoapsis.ortserver.dao.transaction
import org.eclipse.apoapsis.ortserver.dao.utils.toDatabasePrecision
import org.eclipse.apoapsis.ortserver.model.RepositoryType
import org.eclipse.apoapsis.ortserver.model.Severity
import org.eclipse.apoapsis.ortserver.model.SourceCodeOrigin
import org.eclipse.apoapsis.ortserver.model.runs.AnalyzerConfiguration
import org.eclipse.apoapsis.ortserver.model.runs.AnalyzerRun
import org.eclipse.apoapsis.ortserver.model.runs.DependencyGraph
import org.eclipse.apoapsis.ortserver.model.runs.DependencyGraphEdge
import org.eclipse.apoapsis.ortserver.model.runs.DependencyGraphNode
import org.eclipse.apoapsis.ortserver.model.runs.DependencyGraphRoot
import org.eclipse.apoapsis.ortserver.model.runs.Environment
import org.eclipse.apoapsis.ortserver.model.runs.Identifier
import org.eclipse.apoapsis.ortserver.model.runs.Issue
import org.eclipse.apoapsis.ortserver.model.runs.Package
import org.eclipse.apoapsis.ortserver.model.runs.PackageManagerConfiguration
import org.eclipse.apoapsis.ortserver.model.runs.ProcessedDeclaredLicense
import org.eclipse.apoapsis.ortserver.model.runs.Project
import org.eclipse.apoapsis.ortserver.model.runs.RemoteArtifact
import org.eclipse.apoapsis.ortserver.model.runs.ShortestDependencyPath
import org.eclipse.apoapsis.ortserver.model.runs.VcsInfo
import org.eclipse.apoapsis.ortserver.shared.coroutines.Virtual
import org.eclipse.apoapsis.ortserver.utils.test.Integration

import org.jetbrains.exposed.v1.jdbc.selectAll

class DaoAnalyzerRunRepositoryTest : StringSpec({
    tags(Integration)

    val dbExtension = extension(DatabaseTestExtension())

    lateinit var analyzerRunRepository: DaoAnalyzerRunRepository

    var analyzerJobId = -1L

    beforeEach {
        analyzerRunRepository = dbExtension.fixtures.analyzerRunRepository

        analyzerJobId = dbExtension.fixtures.analyzerJob.id
    }

    /**
     * Create an analyzer job for a new ORT run and return its ID. As an ORT run has only one analyzer run, tests that
     * store multiple analyzer runs use a separate ORT run for each.
     */
    suspend fun createAnalyzerJobId(): Long {
        val ortRunId = dbExtension.fixtures.createOrtRun().id
        return dbExtension.fixtures.createAnalyzerJob(ortRunId).id
    }

    "create should create an entry in the database" {
        val createdAnalyzerRun = analyzerRunRepository.create(analyzerJobId, analyzerRun)

        val dbEntry = analyzerRunRepository.get(createdAnalyzerRun.id)

        dbEntry shouldBe analyzerRun.copy(
            id = createdAnalyzerRun.id,
            analyzerJobId = analyzerJobId,
            issues = analyzerRun.issues.map { it.copy(worker = AnalyzerRunDao.ISSUE_WORKER_TYPE) }
        )
    }

    "create should deduplicate packages with empty metadata" {
        val pkg = Package(
            identifier = Identifier("", "", "", ""),
            purl = "",
            cpe = null,
            authors = emptySet(),
            declaredLicenses = emptySet(),
            processedDeclaredLicense = ProcessedDeclaredLicense(null, emptyMap(), emptySet()),
            description = "",
            homepageUrl = "",
            binaryArtifact = RemoteArtifact("", "", ""),
            sourceArtifact = RemoteArtifact("", "", ""),
            vcs = VcsInfo(RepositoryType.UNKNOWN, "", "", ""),
            vcsProcessed = VcsInfo(RepositoryType.UNKNOWN, "", "", "")
        )

        val analyzerRunWithEmptyPackage = analyzerRun.copy(packages = setOf(pkg))

        analyzerRunRepository.create(createAnalyzerJobId(), analyzerRunWithEmptyPackage)
        analyzerRunRepository.create(createAnalyzerJobId(), analyzerRunWithEmptyPackage)

        dbExtension.db.transaction { PackagesTable.selectAll().count() } shouldBe 1
    }

    "create should deduplicate packages with full metadata" {
        analyzerRunRepository.create(createAnalyzerJobId(), analyzerRun)
        analyzerRunRepository.create(createAnalyzerJobId(), analyzerRun)

        dbExtension.db.transaction { PackagesTable.selectAll().count() } shouldBe 1
    }

    "create should not deduplicate packages with different concluded licenses" {
        val concludedLicenses = listOf("LicenseRef-concluded1", "LicenseRef-concluded2", null)

        val createdRunIds = concludedLicenses.map { concludedLicense ->
            analyzerRunRepository.create(
                createAnalyzerJobId(),
                analyzerRun.copy(packages = setOf(pkg.copy(concludedLicense = concludedLicense)))
            ).id
        }

        dbExtension.db.transaction { PackagesTable.selectAll().count() } shouldBe 3

        createdRunIds.map { id ->
            analyzerRunRepository.get(id)?.packages?.single()?.concludedLicense
        } shouldBe concludedLicenses
    }

    "create should persist known and unknown publication dates of packages" {
        val pkgWithDate = createPackage(1).copy(publishedAt = publishedAt)
        val pkgWithoutDate = createPackage(2)

        val createdAnalyzerRun = analyzerRunRepository.create(
            analyzerJobId,
            analyzerRun.copy(packages = setOf(pkgWithDate, pkgWithoutDate))
        )

        val expectedDates = listOf(pkgWithDate.identifier to publishedAt, pkgWithoutDate.identifier to null)

        analyzerRunRepository.get(createdAnalyzerRun.id)?.packages.orEmpty()
            .map { it.identifier to it.publishedAt } should containExactlyInAnyOrder(expectedDates)

        dbExtension.db.transaction {
            PackageDao.all().map { it.mapToModel() }.map { it.identifier to it.publishedAt }
        } should containExactlyInAnyOrder(expectedDates)
    }

    "create should deduplicate packages with a publication date beyond database precision" {
        val publishedAtWithNanos = Instant.parse("2024-05-06T07:08:09.123456789Z")
        val runWithDatedPackage = analyzerRun.copy(packages = setOf(pkg.copy(publishedAt = publishedAtWithNanos)))

        analyzerRunRepository.create(createAnalyzerJobId(), runWithDatedPackage)
        analyzerRunRepository.create(createAnalyzerJobId(), runWithDatedPackage)

        dbExtension.db.transaction {
            PackagesTable.selectAll().map { it[PackagesTable.publishedAt] }
        }.shouldBeSingleton { it shouldBe Instant.parse("2024-05-06T07:08:09.123456Z") }
    }

    "create should not deduplicate packages with different publication dates" {
        val publicationDates = listOf(publishedAt, publishedAt + 1.microseconds, null)

        val createdRunIds = publicationDates.map { date ->
            analyzerRunRepository.create(
                createAnalyzerJobId(),
                analyzerRun.copy(packages = setOf(pkg.copy(publishedAt = date)))
            ).id
        }

        dbExtension.db.transaction { PackagesTable.selectAll().count() } shouldBe 3

        createdRunIds.map { id ->
            analyzerRunRepository.get(id)?.packages?.single()?.publishedAt
        } shouldBe publicationDates
    }

    "create should not deduplicate packages with different source code origins" {
        val sourceCodeOrigins = listOf(
            listOf(SourceCodeOrigin.VCS, SourceCodeOrigin.ARTIFACT),
            listOf(SourceCodeOrigin.ARTIFACT, SourceCodeOrigin.VCS),
            emptyList(),
            null
        )

        val createdRunIds = sourceCodeOrigins.map { origins ->
            analyzerRunRepository.create(
                createAnalyzerJobId(),
                analyzerRun.copy(packages = setOf(pkg.copy(sourceCodeOrigins = origins)))
            ).id
        }

        dbExtension.db.transaction { PackagesTable.selectAll().count() } shouldBe 4

        createdRunIds.map { id ->
            analyzerRunRepository.get(id)?.packages?.single()?.sourceCodeOrigins
        } shouldBe sourceCodeOrigins
    }

    "create should not deduplicate packages with different labels" {
        val labels = listOf(
            mapOf("key1" to "value1", "key2" to "value2"),
            mapOf("key1" to "value1"),
            mapOf("key1" to "other value"),
            emptyMap()
        )

        val createdRunIds = labels.map { packageLabels ->
            analyzerRunRepository.create(
                createAnalyzerJobId(),
                analyzerRun.copy(packages = setOf(pkg.copy(labels = packageLabels)))
            ).id
        }

        dbExtension.db.transaction { PackagesTable.selectAll().count() } shouldBe 4

        createdRunIds.map { id ->
            analyzerRunRepository.get(id)?.packages?.single()?.labels
        } shouldBe labels
    }

    "create should deduplicate projects with empty metadata" {
        val project = Project(
            identifier = Identifier("", "", "", ""),
            cpe = null,
            definitionFilePath = "",
            authors = emptySet(),
            declaredLicenses = emptySet(),
            processedDeclaredLicense = ProcessedDeclaredLicense(null, emptyMap(), emptySet()),
            vcs = VcsInfo(RepositoryType.UNKNOWN, "", "", ""),
            vcsProcessed = VcsInfo(RepositoryType.UNKNOWN, "", "", ""),
            description = "",
            homepageUrl = "",
            scopeNames = emptySet()
        )

        val analyzerRunWithEmptyProject = analyzerRun.copy(projects = setOf(project))

        analyzerRunRepository.create(createAnalyzerJobId(), analyzerRunWithEmptyProject)
        analyzerRunRepository.create(createAnalyzerJobId(), analyzerRunWithEmptyProject)

        dbExtension.db.transaction { ProjectsTable.selectAll().count() } shouldBe 1
    }

    "create should deduplicate projects with full metadata" {
        analyzerRunRepository.create(createAnalyzerJobId(), analyzerRun)
        analyzerRunRepository.create(createAnalyzerJobId(), analyzerRun)

        dbExtension.db.transaction { ProjectsTable.selectAll().count() } shouldBe 1
    }

    "create should handle unique constraint violations" {
        val txCount = 64
        val analyzerJobIds = List(txCount) { createAnalyzerJobId() }

        withContext(Dispatchers.Virtual) {
            analyzerJobIds.mapIndexed { index, jobId ->
                async {
                    val run = analyzerRun.copy(packages = setOf(createPackage(index + 1)))
                    analyzerRunRepository.create(jobId, run)
                }
            }
        }.awaitAll()
    }

    "create should save shortest dependency path for package" {
        val shortestPaths = mapOf(
            pkg.identifier to listOf(
                ShortestDependencyPath(
                    projectIdentifier = project.identifier,
                    scope = "compile",
                    path = emptyList()
                )
            )
        )

        analyzerRunRepository.create(analyzerJobId, analyzerRun, shortestPaths)

        val result = dbExtension.db.transaction {
            ShortestDependencyPathsTable
                .selectAll()
                .map { ShortestDependencyPathDao.wrapRow(it).mapToModel() }
        }

        result.shouldBeSingleton {
            it.projectIdentifier shouldBe project.identifier
            it.scope shouldBe "compile"
            it.path should beEmpty()
        }
    }

    "create should save excluded status for packages and projects" {
        analyzerRunRepository.create(
            analyzerJobId = analyzerJobId,
            analyzerRun = analyzerRun,
            excludedPackageIds = setOf(pkg.identifier),
            excludedProjectIds = setOf(project.identifier)
        )

        dbExtension.db.transaction {
            PackagesAnalyzerRunsTable.selectAll().single()[PackagesAnalyzerRunsTable.excluded] shouldBe true
            ProjectsAnalyzerRunsTable.selectAll().single()[ProjectsAnalyzerRunsTable.excluded] shouldBe true
        }
    }

    "create should save non-excluded status for packages and projects" {
        analyzerRunRepository.create(
            analyzerJobId = analyzerJobId,
            analyzerRun = analyzerRun,
            excludedPackageIds = emptySet(),
            excludedProjectIds = emptySet()
        )

        dbExtension.db.transaction {
            PackagesAnalyzerRunsTable.selectAll().single()[PackagesAnalyzerRunsTable.excluded] shouldBe false
            ProjectsAnalyzerRunsTable.selectAll().single()[ProjectsAnalyzerRunsTable.excluded] shouldBe false
        }
    }

    "create should store an unchanged curated package as the analyzed package" {
        analyzerRunRepository.create(analyzerJobId, analyzerRun, curatedPackages = setOf(pkg))

        dbExtension.db.transaction {
            PackagesTable.selectAll().count() shouldBe 1

            val resolvedPackage = ResolvedPackagesTable.selectAll().single()
            val packageId = PackagesTable.selectAll().single()[PackagesTable.id]

            resolvedPackage[ResolvedPackagesTable.ortRunId].value shouldBe dbExtension.fixtures.ortRun.id
            resolvedPackage[ResolvedPackagesTable.packageId] shouldBe packageId
            resolvedPackage[ResolvedPackagesTable.curatedPackageId] shouldBe packageId
        }
    }

    "create should store a changed curated package as a separate package" {
        val curatedPkg = pkg.copy(
            concludedLicense = "LicenseRef-curated",
            sourceCodeOrigins = listOf(SourceCodeOrigin.ARTIFACT),
            labels = mapOf("curated" to "true")
        )

        val createdRun = analyzerRunRepository.create(analyzerJobId, analyzerRun, curatedPackages = setOf(curatedPkg))

        createdRun.packages shouldBe setOf(pkg)

        dbExtension.db.transaction {
            PackagesTable.selectAll().count() shouldBe 2

            val resolvedPackage = ResolvedPackagesTable.selectAll().single()

            PackageDao[resolvedPackage[ResolvedPackagesTable.packageId]].mapToModel() shouldBe pkg
            PackageDao[resolvedPackage[ResolvedPackagesTable.curatedPackageId]].mapToModel() shouldBe curatedPkg
        }
    }

    "create should deduplicate curated packages across ORT runs" {
        val curatedPkg = pkg.copy(labels = mapOf("curated" to "true"))
        analyzerRunRepository.create(analyzerJobId, analyzerRun, curatedPackages = setOf(curatedPkg))
        analyzerRunRepository.create(createAnalyzerJobId(), analyzerRun, curatedPackages = setOf(curatedPkg))

        dbExtension.db.transaction {
            PackagesTable.selectAll().count() shouldBe 2

            ResolvedPackagesTable.selectAll()
                .map { it[ResolvedPackagesTable.curatedPackageId] }
                .distinct()
                .shouldBeSingleton()
        }
    }

    "create should fail for curated packages without an analyzed package" {
        val otherPkg = createPackage(2)

        shouldThrow<IllegalArgumentException> {
            analyzerRunRepository.create(analyzerJobId, analyzerRun, curatedPackages = setOf(pkg, otherPkg))
        }
    }

    "deleting the ORT run should delete its resolved packages" {
        analyzerRunRepository.create(analyzerJobId, analyzerRun, curatedPackages = setOf(pkg))

        dbExtension.fixtures.ortRunRepository.delete(dbExtension.fixtures.ortRun.id)

        dbExtension.db.transaction { ResolvedPackagesTable.selectAll().count() } shouldBe 0
    }

    "create should store the projects as resolved projects" {
        analyzerRunRepository.create(analyzerJobId, analyzerRun, excludedProjectIds = setOf(project.identifier))

        dbExtension.db.transaction {
            val resolvedProject = ResolvedProjectsTable.selectAll().single()
            val storedProject = ProjectsTable.selectAll().single()

            resolvedProject[ResolvedProjectsTable.ortRunId].value shouldBe dbExtension.fixtures.ortRun.id
            resolvedProject[ResolvedProjectsTable.identifierId] shouldBe storedProject[ProjectsTable.identifierId]
            resolvedProject[ResolvedProjectsTable.projectId] shouldBe storedProject[ProjectsTable.id]
            resolvedProject[ResolvedProjectsTable.licensesResolved] shouldBe false
        }
    }

    "create should store a resolved project for each ORT run that shares a project" {
        val otherOrtRunId = dbExtension.fixtures.createOrtRun().id
        val otherAnalyzerJobId = dbExtension.fixtures.createAnalyzerJob(otherOrtRunId).id

        analyzerRunRepository.create(analyzerJobId, analyzerRun)
        analyzerRunRepository.create(otherAnalyzerJobId, analyzerRun)

        dbExtension.db.transaction {
            ProjectsTable.selectAll().count() shouldBe 1

            ResolvedProjectsTable.selectAll().map { it[ResolvedProjectsTable.ortRunId].value } should
                containExactlyInAnyOrder(dbExtension.fixtures.ortRun.id, otherOrtRunId)
        }
    }

    "deleting the ORT run should delete its resolved projects" {
        analyzerRunRepository.create(analyzerJobId, analyzerRun)

        dbExtension.fixtures.ortRunRepository.delete(dbExtension.fixtures.ortRun.id)

        dbExtension.db.transaction { ResolvedProjectsTable.selectAll().count() } shouldBe 0
    }

    "get should return null" {
        analyzerRunRepository.get(1L).shouldBeNull()
    }
})

private suspend fun DaoAnalyzerRunRepository.create(
    analyzerJobId: Long,
    analyzerRun: AnalyzerRun,
    shortestDependencyPaths: Map<Identifier, List<ShortestDependencyPath>> = emptyMap(),
    excludedPackageIds: Set<Identifier> = emptySet(),
    excludedProjectIds: Set<Identifier> = emptySet(),
    curatedPackages: Set<Package> = emptySet()
) = create(
    analyzerJobId = analyzerJobId,
    startTime = analyzerRun.startTime,
    endTime = analyzerRun.endTime,
    environment = analyzerRun.environment,
    config = analyzerRun.config,
    projects = analyzerRun.projects,
    packages = analyzerRun.packages,
    issues = analyzerRun.issues,
    dependencyGraphs = analyzerRun.dependencyGraphs,
    shortestDependencyPaths = shortestDependencyPaths,
    excludedPackageIds = excludedPackageIds,
    excludedProjectIds = excludedProjectIds,
    curatedPackages = curatedPackages
)

private val analyzerConfiguration = AnalyzerConfiguration(
    allowDynamicVersions = true,
    enabledPackageManagers = listOf("Gradle", "NPM", "Yarn"),
    disabledPackageManagers = listOf("Maven", "Pub"),
    packageManagers = mapOf(
        "Gradle" to PackageManagerConfiguration(
            mustRunAfter = listOf("NPM")
        ),
        "NPM" to PackageManagerConfiguration(
            options = mapOf("legacyPeerDeps" to "true")
        ),
        "Yarn" to PackageManagerConfiguration(
            options = emptyMap()
        )
    ),
    skipExcluded = false
)

private val project = Project(
    identifier = Identifier(
        type = "type",
        namespace = "namespace",
        name = "project",
        version = "version"
    ),
    cpe = "cpe",
    definitionFilePath = "definitionFilePath",
    authors = setOf("author1", "author2"),
    declaredLicenses = setOf(
        "LicenseRef-declared",
        "LicenseRef-toBeMapped1",
        "LicenseRef-toBeMapped2",
        "LicenseRef-unmapped1",
        "LicenseRef-unmapped2"
    ),
    processedDeclaredLicense = ProcessedDeclaredLicense(
        spdxExpression = "LicenseRef-declared OR LicenseRef-mapped1 OR LicenseRef-mapped2",
        mappedLicenses = mapOf(
            "LicenseRef-toBeMapped1" to "LicenseRef-mapped1",
            "LicenseRef-toBeMapped2" to "LicenseRef-mapped2"
        ),
        unmappedLicenses = setOf("LicenseRef-unmapped1", "LicenseRef-unmapped2")
    ),
    vcs = VcsInfo(
        type = RepositoryType.GIT,
        url = "https://example.com/project.git",
        revision = "revision",
        path = "path"
    ),
    vcsProcessed = VcsInfo(
        type = RepositoryType.GIT,
        url = "https://example.com/projectProcessed.git",
        revision = "revisionProcessed",
        path = "pathProcessed"
    ),
    description = "description",
    homepageUrl = "https://example.com",
    scopeNames = setOf("compile")
)

private val pkg = createPackage(1)

private val publishedAt = Instant.parse("2024-05-06T07:08:09.123456Z")

private fun createPackage(index: Int) = Package(
    identifier = Identifier(
        type = "type",
        namespace = "namespace",
        name = "package$index",
        version = "version"
    ),
    purl = "purl",
    cpe = "cpe",
    authors = setOf("author1", "author2"),
    declaredLicenses = setOf(
        "LicenseRef-declared",
        "LicenseRef-toBeMapped1",
        "LicenseRef-toBeMapped2",
        "LicenseRef-unmapped1",
        "LicenseRef-unmapped2"
    ),
    processedDeclaredLicense = ProcessedDeclaredLicense(
        spdxExpression = "LicenseRef-declared OR LicenseRef-mapped1 OR LicenseRef-mapped2",
        mappedLicenses = mapOf(
            "LicenseRef-toBeMapped1" to "LicenseRef-mapped1",
            "LicenseRef-toBeMapped2" to "LicenseRef-mapped2"
        ),
        unmappedLicenses = setOf("LicenseRef-unmapped1", "LicenseRef-unmapped2")
    ),
    concludedLicense = "LicenseRef-concluded",
    description = "description",
    homepageUrl = "https://example.com",
    binaryArtifact = RemoteArtifact(
        url = "https://example.com/binary$index.zip",
        hashValue = "",
        hashAlgorithm = ""
    ),
    sourceArtifact = RemoteArtifact(
        url = "https://example.com/source$index.zip",
        hashValue = "0123456789abcdef0123456789abcdef01234567",
        hashAlgorithm = "SHA-1"
    ),
    vcs = VcsInfo(
        type = RepositoryType.GIT,
        url = "https://example.com/package$index.git",
        revision = "revision",
        path = "path"
    ),
    vcsProcessed = VcsInfo(
        type = RepositoryType.GIT,
        url = "https://example.com/package${index}Processed.git",
        revision = "revisionProcessed",
        path = "pathProcessed"
    ),
    sourceCodeOrigins = listOf(SourceCodeOrigin.VCS, SourceCodeOrigin.ARTIFACT),
    labels = mapOf("key1" to "value1", "key2" to "value2")
)

private val dependencyGraphs = mapOf(
    "Maven" to DependencyGraph(
        packages = listOf(
            Identifier(
                type = "type",
                namespace = "namespace",
                name = "package",
                version = "version"
            ),
            Identifier(
                type = "type",
                namespace = "namespace",
                name = "project",
                version = "version"
            )
        ),
        nodes = listOf(
            DependencyGraphNode(
                pkg = 0,
                fragment = 0,
                linkage = "DYNAMIC",
                emptyList()
            ),
            DependencyGraphNode(
                pkg = 1,
                fragment = 0,
                linkage = "DYNAMIC",
                emptyList()
            )
        ),
        edges = setOf(
            DependencyGraphEdge(
                from = 1,
                to = 0
            )
        ),
        scopes = mapOf(
            "compile" to listOf(
                DependencyGraphRoot(
                    root = 1,
                    fragment = 0
                )
            )
        )
    )
)

private val variables = mapOf(
    "SHELL" to "/bin/bash",
    "TERM" to "xterm-256color"
)

private val environment = Environment(
    ortVersion = "1.0",
    javaVersion = "11.0.16",
    os = "Linux",
    processors = 8,
    maxMemory = 8321499136,
    variables = variables
)

private val identifier = Identifier(
    type = "type",
    namespace = "namespace",
    name = "name",
    version = "version"
)

private val issue = Issue(
    timestamp = Clock.System.now().toDatabasePrecision(),
    source = "NexusIq",
    message = "message",
    severity = Severity.ERROR,
    identifier = identifier,
    worker = "advisor"
)

private val analyzerRun = AnalyzerRun(
    id = -1L,
    analyzerJobId = -1L,
    startTime = Clock.System.now().toDatabasePrecision(),
    endTime = Clock.System.now().toDatabasePrecision(),
    environment = environment,
    config = analyzerConfiguration,
    projects = setOf(project),
    packages = setOf(pkg),
    issues = listOf(issue.copy(identifier = pkg.identifier)),
    dependencyGraphs = dependencyGraphs
)
