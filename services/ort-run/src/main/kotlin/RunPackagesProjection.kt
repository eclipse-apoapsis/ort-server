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

import org.eclipse.apoapsis.ortserver.api.v1.mapping.mapToApi
import org.eclipse.apoapsis.ortserver.api.v1.model.PackageCuration as ApiPackageCuration
import org.eclipse.apoapsis.ortserver.api.v1.model.RemoteArtifact as ApiRemoteArtifact
import org.eclipse.apoapsis.ortserver.api.v1.model.ShortestDependencyPath as ApiShortestDependencyPath
import org.eclipse.apoapsis.ortserver.api.v1.model.SourceCodeOrigin as ApiSourceCodeOrigin
import org.eclipse.apoapsis.ortserver.api.v1.model.VcsInfo as ApiVcsInfo
import org.eclipse.apoapsis.ortserver.components.projections.ProjectionBuilder
import org.eclipse.apoapsis.ortserver.dao.queries.analyzer.GetPackagesByIdsQuery
import org.eclipse.apoapsis.ortserver.dao.repositories.analyzerrun.PackagesAnalyzerRunsTable
import org.eclipse.apoapsis.ortserver.dao.repositories.analyzerrun.PackagesTable
import org.eclipse.apoapsis.ortserver.dao.repositories.analyzerrun.ProjectsTable
import org.eclipse.apoapsis.ortserver.dao.repositories.analyzerrun.ShortestDependencyPathsTable
import org.eclipse.apoapsis.ortserver.dao.repositories.ortrun.OrtRunsTable
import org.eclipse.apoapsis.ortserver.dao.repositories.ortrun.ResolvedPackagesTable
import org.eclipse.apoapsis.ortserver.dao.repositories.resolvedconfiguration.CuratedPackagesTable
import org.eclipse.apoapsis.ortserver.dao.tables.shared.IdentifiersTable
import org.eclipse.apoapsis.ortserver.dao.utils.jsonb
import org.eclipse.apoapsis.ortserver.model.runs.Identifier
import org.eclipse.apoapsis.ortserver.model.runs.Package
import org.eclipse.apoapsis.ortserver.model.runs.ShortestDependencyPath
import org.eclipse.apoapsis.ortserver.model.runs.repository.PackageCuration

import org.jetbrains.exposed.v1.core.JoinType
import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.datetime.timestamp
import org.jetbrains.exposed.v1.jdbc.batchInsert
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.select

import org.ossreviewtoolkit.model.CuratedPackage as OrtCuratedPackage

/**
 * The table of the projection of the packages of an ORT run. It contains one row for each package of the run, with the
 * curations applied by ORT.
 */
internal object ProjectedRunPackagesTable : Table("projected_run_packages") {
    val ortRunId = long("ort_run_id")
    val identifierId = long("identifier_id")
    val identifierType = text("identifier_type")
    val identifierNamespace = text("identifier_namespace")
    val identifierName = text("identifier_name")
    val identifierVersion = text("identifier_version")
    val purl = text("purl")
    val cpe = text("cpe").nullable()
    val concludedLicense = text("concluded_license").nullable()
    val processedDeclaredLicense = text("processed_declared_license").nullable()
    val unmappedDeclaredLicenses = array<String>("unmapped_declared_licenses")
    val mappedDeclaredLicenses = jsonb<Map<String, String>>("mapped_declared_licenses")
    val declaredLicenses = jsonb<Set<String>>("declared_licenses")
    val authors = jsonb<Set<String>>("authors")
    val description = text("description")
    val homepageUrl = text("homepage_url")
    val binaryArtifact = jsonb<ApiRemoteArtifact>("binary_artifact")
    val sourceArtifact = jsonb<ApiRemoteArtifact>("source_artifact")
    val vcs = jsonb<ApiVcsInfo>("vcs")
    val vcsProcessed = jsonb<ApiVcsInfo>("vcs_processed")
    val isMetadataOnly = bool("is_metadata_only")
    val isModified = bool("is_modified")
    val sourceCodeOrigins = jsonb<List<ApiSourceCodeOrigin>>("source_code_origins").nullable()
    val labels = jsonb<Map<String, String>>("labels")
    val publishedAt = timestamp("published_at").nullable()
    val curations = jsonb<List<ApiPackageCuration>>("curations")
    val shortestDependencyPaths = jsonb<List<ApiShortestDependencyPath>>("shortest_dependency_paths")
    val isDirectDependency = bool("is_direct_dependency")
    val excluded = bool("excluded")

    override val primaryKey = PrimaryKey(ortRunId, identifierId)
}

/**
 * A [ProjectionBuilder] for the projection of the packages of an ORT run. The projection contains only data stored by
 * the analyzer, so it can be built as soon as the analyzer has stored its run. To limit the memory used for large
 * runs, the projection is built in chunks of [chunkSize] packages.
 */
class RunPackagesProjectionBuilder(private val chunkSize: Int = DEFAULT_CHUNK_SIZE) : ProjectionBuilder {
    companion object {
        /** The type of the projection. */
        const val TYPE = "run-packages"

        /** The current version of the schema of the projection. */
        const val SCHEMA_VERSION = 1

        /** The default number of packages for which the projection is built at once. */
        const val DEFAULT_CHUNK_SIZE = 500
    }

    init {
        require(chunkSize > 0) { "The chunk size must be positive, but was $chunkSize." }
    }

    override val type = TYPE

    override val schemaVersion = SCHEMA_VERSION

    override suspend fun build(ortRunId: Long) {
        ProjectedRunPackagesTable.deleteWhere { ProjectedRunPackagesTable.ortRunId eq ortRunId }

        val analyzerRunId = OrtRunsTable.getAnalyzerRunIdById(ortRunId) ?: return
        val analyzedPackages = getAnalyzedPackages(ortRunId, analyzerRunId)

        // TODO: Remove the fallback for ORT runs without resolved packages.
        val hasResolvedPackages = analyzedPackages.any { it.curatedPackageId != null }

        val curationsByIdentifier = CuratedPackagesTable.getForOrtRunId(ortRunId)

        analyzedPackages.chunked(chunkSize).forEach { chunk ->
            buildChunk(ortRunId, analyzerRunId, chunk, hasResolvedPackages, curationsByIdentifier)
        }
    }

    /** Build the projection for the given [chunk] of packages of the ORT run with the given [ortRunId]. */
    private fun buildChunk(
        ortRunId: Long,
        analyzerRunId: Long,
        chunk: List<AnalyzedPackage>,
        hasResolvedPackages: Boolean,
        curationsByIdentifier: Map<Identifier, List<Pair<String, PackageCuration>>>
    ) {
        val curatedPackages = getCuratedPackages(chunk, hasResolvedPackages, curationsByIdentifier)
        val shortestPathsByPackageId = getShortestDependencyPaths(analyzerRunId, chunk.map { it.packageId })

        ProjectedRunPackagesTable.batchInsert(chunk, shouldReturnGeneratedValues = false) { analyzedPackage ->
            val pkg = curatedPackages.getValue(analyzedPackage.packageId)
            val shortestPaths = shortestPathsByPackageId[analyzedPackage.packageId].orEmpty()
            val curations = curationsByIdentifier[pkg.identifier].orEmpty().map { (providerName, curation) ->
                ApiPackageCuration(providerName, curation.data.mapToApi())
            }

            this[ProjectedRunPackagesTable.ortRunId] = ortRunId
            this[ProjectedRunPackagesTable.identifierId] = analyzedPackage.identifierId
            this[ProjectedRunPackagesTable.identifierType] = pkg.identifier.type
            this[ProjectedRunPackagesTable.identifierNamespace] = pkg.identifier.namespace
            this[ProjectedRunPackagesTable.identifierName] = pkg.identifier.name
            this[ProjectedRunPackagesTable.identifierVersion] = pkg.identifier.version
            this[ProjectedRunPackagesTable.purl] = pkg.purl
            this[ProjectedRunPackagesTable.cpe] = pkg.cpe
            this[ProjectedRunPackagesTable.concludedLicense] = pkg.concludedLicense
            this[ProjectedRunPackagesTable.processedDeclaredLicense] = pkg.processedDeclaredLicense.spdxExpression
            this[ProjectedRunPackagesTable.unmappedDeclaredLicenses] =
                pkg.processedDeclaredLicense.unmappedLicenses.sorted()
            this[ProjectedRunPackagesTable.mappedDeclaredLicenses] = pkg.processedDeclaredLicense.mappedLicenses
            this[ProjectedRunPackagesTable.declaredLicenses] = pkg.declaredLicenses
            this[ProjectedRunPackagesTable.authors] = pkg.authors
            this[ProjectedRunPackagesTable.description] = pkg.description
            this[ProjectedRunPackagesTable.homepageUrl] = pkg.homepageUrl
            this[ProjectedRunPackagesTable.binaryArtifact] = pkg.binaryArtifact.mapToApi()
            this[ProjectedRunPackagesTable.sourceArtifact] = pkg.sourceArtifact.mapToApi()
            this[ProjectedRunPackagesTable.vcs] = pkg.vcs.mapToApi()
            this[ProjectedRunPackagesTable.vcsProcessed] = pkg.vcsProcessed.mapToApi()
            this[ProjectedRunPackagesTable.isMetadataOnly] = pkg.isMetadataOnly
            this[ProjectedRunPackagesTable.isModified] = pkg.isModified
            this[ProjectedRunPackagesTable.sourceCodeOrigins] = pkg.sourceCodeOrigins?.map { it.mapToApi() }
            this[ProjectedRunPackagesTable.labels] = pkg.labels
            this[ProjectedRunPackagesTable.publishedAt] = pkg.publishedAt
            this[ProjectedRunPackagesTable.curations] = curations
            this[ProjectedRunPackagesTable.shortestDependencyPaths] = shortestPaths.map { it.mapToApi() }
            this[ProjectedRunPackagesTable.isDirectDependency] = shortestPaths.any { it.path.isEmpty() }
            this[ProjectedRunPackagesTable.excluded] = analyzedPackage.excluded
        }
    }

    /**
     * Return the packages of the analyzer run with the given [analyzerRunId], together with the curated packages
     * resolved by ORT for the ORT run with the given [ortRunId], if they were stored.
     */
    private fun getAnalyzedPackages(ortRunId: Long, analyzerRunId: Long): List<AnalyzedPackage> =
        PackagesAnalyzerRunsTable
            .innerJoin(PackagesTable)
            .join(ResolvedPackagesTable, JoinType.LEFT) {
                (ResolvedPackagesTable.ortRunId eq ortRunId) and
                    (ResolvedPackagesTable.packageId eq PackagesAnalyzerRunsTable.packageId)
            }
            .select(
                PackagesAnalyzerRunsTable.packageId,
                PackagesAnalyzerRunsTable.excluded,
                PackagesTable.identifierId,
                ResolvedPackagesTable.curatedPackageId
            )
            .where { PackagesAnalyzerRunsTable.analyzerRunId eq analyzerRunId }
            .orderBy(PackagesTable.identifierId)
            .map { row ->
                AnalyzedPackage(
                    packageId = row[PackagesAnalyzerRunsTable.packageId].value,
                    identifierId = row[PackagesTable.identifierId].value,
                    excluded = row[PackagesAnalyzerRunsTable.excluded],
                    curatedPackageId = row.getOrNull(ResolvedPackagesTable.curatedPackageId)?.value
                )
            }

    /**
     * Return the packages of the given [chunk] with the curations applied by ORT, keyed by the ID of the analyzed
     * package. If the ORT run [has resolved packages][hasResolvedPackages], these are the curated packages stored by
     * the analyzer. Packages without a resolved package are taken as analyzed.
     */
    private fun getCuratedPackages(
        chunk: List<AnalyzedPackage>,
        hasResolvedPackages: Boolean,
        curationsByIdentifier: Map<Identifier, List<Pair<String, PackageCuration>>>
    ): Map<Long, Package> {
        if (!hasResolvedPackages) {
            // TODO: Remove the fallback for ORT runs without resolved packages.
            return GetPackagesByIdsQuery(chunk.map { it.packageId }).execute()
                .mapValues { (_, pkg) -> pkg.applyCurations(curationsByIdentifier) }
        }

        val packageIdsToLoad = chunk.associate { it.packageId to (it.curatedPackageId ?: it.packageId) }
        val packagesById = GetPackagesByIdsQuery(packageIdsToLoad.values).execute()

        return packageIdsToLoad.mapValues { (_, idToLoad) -> packagesById.getValue(idToLoad) }
    }

    /**
     * Return the shortest dependency paths of the packages with the given [packageIds] in the analyzer run with the
     * given [analyzerRunId], keyed by the ID of the package.
     */
    private fun getShortestDependencyPaths(
        analyzerRunId: Long,
        packageIds: List<Long>
    ): Map<Long, List<ShortestDependencyPath>> =
        ShortestDependencyPathsTable
            .innerJoin(ProjectsTable)
            .join(IdentifiersTable, JoinType.INNER, ProjectsTable.identifierId, IdentifiersTable.id)
            .select(
                ShortestDependencyPathsTable.packageId,
                ShortestDependencyPathsTable.scope,
                ShortestDependencyPathsTable.path,
                IdentifiersTable.type,
                IdentifiersTable.namespace,
                IdentifiersTable.name,
                IdentifiersTable.version
            )
            .where {
                (ShortestDependencyPathsTable.analyzerRunId eq analyzerRunId) and
                    (ShortestDependencyPathsTable.packageId inList packageIds)
            }
            .orderBy(ShortestDependencyPathsTable.id)
            .groupBy(
                { it[ShortestDependencyPathsTable.packageId].value },
                {
                    ShortestDependencyPath(
                        projectIdentifier = Identifier(
                            type = it[IdentifiersTable.type],
                            namespace = it[IdentifiersTable.namespace],
                            name = it[IdentifiersTable.name],
                            version = it[IdentifiersTable.version]
                        ),
                        scope = it[ShortestDependencyPathsTable.scope],
                        path = it[ShortestDependencyPathsTable.path]
                    )
                }
            )
}

/**
 * A package of an analyzer run with the ID of the [package as analyzed][packageId], the ID of its [identifier]
 * [identifierId], whether it is [excluded], and the ID of the [package with the curations applied by ORT]
 * [curatedPackageId], or `null` if the ORT run has no resolved package for it.
 */
private data class AnalyzedPackage(
    val packageId: Long,
    val identifierId: Long,
    val excluded: Boolean,
    val curatedPackageId: Long?
)

/**
 * Apply the curations of the ORT run in [curationsByIdentifier] to this package. This is only needed for ORT runs
 * without resolved packages, because newer ORT runs store the packages with the curations applied by ORT.
 *
 * TODO: Remove the fallback for ORT runs without resolved packages.
 */
internal fun Package.applyCurations(
    curationsByIdentifier: Map<Identifier, List<Pair<String, PackageCuration>>>
): Package {
    // Like ORT, apply the curations with the lowest priority first, so that those with the highest priority win.
    val curations = curationsByIdentifier[identifier].orEmpty().asReversed()

    return curations.fold(OrtCuratedPackage(mapToOrt())) { curatedPackage, (_, curation) ->
        curation.mapToOrt().apply(curatedPackage)
    }.metadata.mapToModel()
}
