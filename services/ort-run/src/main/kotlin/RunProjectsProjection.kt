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
import org.eclipse.apoapsis.ortserver.api.v1.model.VcsInfo as ApiVcsInfo
import org.eclipse.apoapsis.ortserver.components.projections.ProjectionBuilder
import org.eclipse.apoapsis.ortserver.dao.queries.analyzer.GetProjectsByIdsQuery
import org.eclipse.apoapsis.ortserver.dao.repositories.analyzerrun.ProjectsAnalyzerRunsTable
import org.eclipse.apoapsis.ortserver.dao.repositories.analyzerrun.ProjectsTable
import org.eclipse.apoapsis.ortserver.dao.repositories.ortrun.OrtRunsTable
import org.eclipse.apoapsis.ortserver.dao.utils.jsonb

import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.batchInsert
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.select

/** The table of the projection of the projects of an ORT run. It contains one row for each project of the run. */
internal object ProjectedRunProjectsTable : Table("projected_run_projects") {
    val ortRunId = long("ort_run_id")
    val identifierId = long("identifier_id")
    val identifierType = text("identifier_type")
    val identifierNamespace = text("identifier_namespace")
    val identifierName = text("identifier_name")
    val identifierVersion = text("identifier_version")
    val cpe = text("cpe").nullable()
    val definitionFilePath = text("definition_file_path")
    val processedDeclaredLicense = text("processed_declared_license").nullable()
    val unmappedDeclaredLicenses = array<String>("unmapped_declared_licenses")
    val mappedDeclaredLicenses = jsonb<Map<String, String>>("mapped_declared_licenses")
    val declaredLicenses = jsonb<Set<String>>("declared_licenses")
    val authors = jsonb<Set<String>>("authors")
    val vcs = jsonb<ApiVcsInfo>("vcs")
    val vcsProcessed = jsonb<ApiVcsInfo>("vcs_processed")
    val description = text("description")
    val homepageUrl = text("homepage_url")
    val scopeNames = jsonb<Set<String>>("scope_names")
    val excluded = bool("excluded")

    override val primaryKey = PrimaryKey(ortRunId, identifierId)
}

/**
 * A [ProjectionBuilder] for the projection of the projects of an ORT run. The projection contains only data stored by
 * the analyzer, so it can be built as soon as the analyzer has stored its run. To limit the memory used for large
 * runs, the projection is built in chunks of [chunkSize] projects.
 */
class RunProjectsProjectionBuilder(private val chunkSize: Int = DEFAULT_CHUNK_SIZE) : ProjectionBuilder {
    companion object {
        /** The type of the projection. */
        const val TYPE = "run-projects"

        /** The current version of the schema of the projection. */
        const val SCHEMA_VERSION = 1

        /** The default number of projects for which the projection is built at once. */
        const val DEFAULT_CHUNK_SIZE = 500
    }

    init {
        require(chunkSize > 0) { "The chunk size must be positive, but was $chunkSize." }
    }

    override val type = TYPE

    override val schemaVersion = SCHEMA_VERSION

    override suspend fun build(ortRunId: Long) {
        ProjectedRunProjectsTable.deleteWhere { ProjectedRunProjectsTable.ortRunId eq ortRunId }

        val analyzerRunId = OrtRunsTable.getAnalyzerRunIdById(ortRunId) ?: return

        getAnalyzedProjects(analyzerRunId).chunked(chunkSize).forEach { chunk -> buildChunk(ortRunId, chunk) }
    }

    /** Build the projection for the given [chunk] of projects of the ORT run with the given [ortRunId]. */
    private fun buildChunk(ortRunId: Long, chunk: List<AnalyzedProject>) {
        val projectsById = GetProjectsByIdsQuery(chunk.map { it.projectId }).execute()

        ProjectedRunProjectsTable.batchInsert(chunk, shouldReturnGeneratedValues = false) { analyzedProject ->
            val project = projectsById.getValue(analyzedProject.projectId)

            this[ProjectedRunProjectsTable.ortRunId] = ortRunId
            this[ProjectedRunProjectsTable.identifierId] = analyzedProject.identifierId
            this[ProjectedRunProjectsTable.identifierType] = project.identifier.type
            this[ProjectedRunProjectsTable.identifierNamespace] = project.identifier.namespace
            this[ProjectedRunProjectsTable.identifierName] = project.identifier.name
            this[ProjectedRunProjectsTable.identifierVersion] = project.identifier.version
            this[ProjectedRunProjectsTable.cpe] = project.cpe
            this[ProjectedRunProjectsTable.definitionFilePath] = project.definitionFilePath
            this[ProjectedRunProjectsTable.processedDeclaredLicense] = project.processedDeclaredLicense.spdxExpression
            this[ProjectedRunProjectsTable.unmappedDeclaredLicenses] =
                project.processedDeclaredLicense.unmappedLicenses.sorted()
            this[ProjectedRunProjectsTable.mappedDeclaredLicenses] = project.processedDeclaredLicense.mappedLicenses
            this[ProjectedRunProjectsTable.declaredLicenses] = project.declaredLicenses
            this[ProjectedRunProjectsTable.authors] = project.authors
            this[ProjectedRunProjectsTable.vcs] = project.vcs.mapToApi()
            this[ProjectedRunProjectsTable.vcsProcessed] = project.vcsProcessed.mapToApi()
            this[ProjectedRunProjectsTable.description] = project.description
            this[ProjectedRunProjectsTable.homepageUrl] = project.homepageUrl
            this[ProjectedRunProjectsTable.scopeNames] = project.scopeNames
            this[ProjectedRunProjectsTable.excluded] = analyzedProject.excluded
        }
    }

    /** Return the projects of the analyzer run with the given [analyzerRunId]. */
    private fun getAnalyzedProjects(analyzerRunId: Long): List<AnalyzedProject> =
        ProjectsAnalyzerRunsTable
            .innerJoin(ProjectsTable)
            .select(ProjectsAnalyzerRunsTable.projectId, ProjectsAnalyzerRunsTable.excluded, ProjectsTable.identifierId)
            .where { ProjectsAnalyzerRunsTable.analyzerRunId eq analyzerRunId }
            .orderBy(ProjectsTable.identifierId)
            .map { row ->
                AnalyzedProject(
                    projectId = row[ProjectsAnalyzerRunsTable.projectId].value,
                    identifierId = row[ProjectsTable.identifierId].value,
                    excluded = row[ProjectsAnalyzerRunsTable.excluded]
                )
            }
}

/**
 * A project of an analyzer run with the ID of the [stored project][projectId], the ID of its [identifier]
 * [identifierId], and whether it is [excluded].
 */
private data class AnalyzedProject(val projectId: Long, val identifierId: Long, val excluded: Boolean)
