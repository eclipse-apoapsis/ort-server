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
package org.eclipse.apoapsis.ortserver.api.v1.model

import kotlinx.serialization.Serializable

import org.eclipse.apoapsis.ortserver.shared.apimodel.Identifier

/** Which data is available for the detected licenses of an ORT run. */
@Serializable
enum class DetectedLicensesState {
    /** The findings were not stored yet, or the run was created before this data was stored. */
    NOT_AVAILABLE,

    /** The findings are available as detected, the configuration of the run was not applied to them. */
    RESOLVED,

    /** The findings are available with the configuration of the run applied to them. */
    CONFIGURED
}

/** The status of a license finding. */
@Serializable
enum class LicenseFindingStatus {
    /** The finding is used as it was detected. */
    INCLUDED,

    /** The license of the finding was changed by a license finding curation. */
    CURATED,

    /** The finding is in a file that is matched by a path exclude. */
    EXCLUDED,

    /** The finding was removed by a license finding curation. */
    REMOVED
}

/** The status of a copyright finding. */
@Serializable
enum class CopyrightFindingStatus {
    /** The finding is matched to at least one license finding. */
    MATCHED,

    /** The finding is not matched to a license finding. */
    UNMATCHED,

    /** The statement of the finding is copyright garbage, so the finding is ignored. */
    GARBAGE,

    /** The finding is in a file that is matched by a path exclude. */
    EXCLUDED
}

/** A license category of the license classifications of an ORT run. */
@Serializable
data class LicenseCategory(
    val name: String,

    /** The description of the category, which is empty if there is none. */
    val description: String
)

/** The data that is available for the detected licenses of an ORT run. */
@Serializable
data class DetectedLicensesInfo(
    val state: DetectedLicensesState,

    /**
     * The license categories that are assigned to at least one license of the findings. They are only known in the
     * state [DetectedLicensesState.CONFIGURED].
     */
    val categories: List<LicenseCategory>,

    /** The names of the scanners that created the findings, which the findings can be filtered by. */
    val scanners: List<String>
)

/** The findings of an ORT run for a single license. */
@Serializable
data class DetectedLicenseSummary(
    val license: String,

    /** The names of the license categories of the license, which are empty if they are not known. */
    val categories: Set<String>,

    /** The number of findings whose expression contains the license. */
    val findingCount: Long,

    /** The number of packages and projects with these findings. */
    val packageCount: Long
)

/** The findings of an ORT run for a license expression. */
@Serializable
data class DetectedLicenseExpressionSummary(
    val expression: String,

    /** The single licenses the expression consists of. */
    val licenses: List<String>,

    /** The number of findings with the expression. */
    val findingCount: Long,

    /** The number of packages and projects with these findings. */
    val packageCount: Long
)

/** The findings of an ORT run for a package or project. */
@Serializable
data class DetectedLicensePackageSummary(
    val identifier: Identifier,

    /** The package URL of the package. Projects have no package URL. */
    val purl: String? = null,

    /** Whether this is a project. */
    val isProject: Boolean,

    /** Whether the package or project is excluded. */
    val excluded: Boolean,

    /** The number of findings of the package or project. */
    val findingCount: Long,

    /** The number of different license expressions of these findings. */
    val expressionCount: Long
)

/** A license finding curation that was applied to a license finding. */
@Serializable
data class AppliedLicenseFindingCuration(
    val path: String,
    val startLines: List<Int> = emptyList(),
    val lineCount: Int? = null,
    val detectedLicense: String? = null,
    val concludedLicense: String,
    val reason: String,
    val comment: String = ""
)

/** The scanner that created a finding. */
@Serializable
data class DetectedFindingScanner(
    val name: String,
    val version: String,

    /** The configuration of the scanner that affects its results, like its command line options. */
    val configuration: String
)

/**
 * The provenance that was scanned for a finding, which is either a source artifact or a repository. If the file of the
 * finding is part of a sub-repository, the repository is the sub-repository.
 */
@Serializable
data class DetectedFindingProvenance(
    /** The source artifact that was scanned, if the finding is from a source artifact. */
    val sourceArtifact: RemoteArtifact? = null,

    /**
     * The repository that was scanned, if the finding is from a repository. The revision is the one that was scanned.
     * The path is always empty, as repositories are scanned as a whole.
     */
    val vcs: VcsInfo? = null,

    /**
     * The path of the sub-repository the file of the finding is part of, which is also the start of the path of the
     * file. It is not set for a file of the root repository or of a source artifact.
     */
    val subRepositoryPath: String? = null
)

/** A license finding that ORT assigns to a package or project of an ORT run. */
@Serializable
data class DetectedLicenseFinding(
    val identifier: Identifier,

    /** The path of the file as ORT reports it for the package or project. */
    val path: String,

    val startLine: Int,
    val endLine: Int,
    val score: Float? = null,

    /** The SHA-1 checksum of the file, if it is available. */
    val sha1: String? = null,

    /** The SHA-1-GIT checksum of the file, if it is available. */
    val sha1git: String? = null,

    /** The package URL of the package. Projects have no package URL. */
    val purl: String? = null,

    /** The scanner that created the finding. */
    val scanner: DetectedFindingScanner,

    /** The provenance that was scanned. */
    val provenance: DetectedFindingProvenance,

    /**
     * The license expression of the finding after applying the [curation]. If the finding was removed, this is the
     * [detectedExpression].
     */
    val expression: String,

    /** The license expression of the finding as it was detected. */
    val detectedExpression: String,

    val status: LicenseFindingStatus,

    /** The single licenses the [expression] consists of. */
    val licenses: List<String>,

    /** The [licenses] that are not part of the effective license of the package because of a license choice. */
    val notChosenLicenses: List<String>,

    /** The license finding curation that was applied to the finding, if any. */
    val curation: AppliedLicenseFindingCuration? = null,

    /** The path excludes that match the file of the finding. */
    val pathExcludes: List<PathExclude>
)

/** A copyright finding that ORT assigns to a package or project of an ORT run. */
@Serializable
data class DetectedCopyrightFinding(
    val identifier: Identifier,

    /** The path of the file as ORT reports it for the package or project. */
    val path: String,

    val startLine: Int,
    val endLine: Int,

    /** The SHA-1 checksum of the file, if it is available. */
    val sha1: String? = null,

    /** The SHA-1-GIT checksum of the file, if it is available. */
    val sha1git: String? = null,

    /** The package URL of the package. Projects have no package URL. */
    val purl: String? = null,

    /** The scanner that created the finding. */
    val scanner: DetectedFindingScanner,

    /** The provenance that was scanned. */
    val provenance: DetectedFindingProvenance,

    val statement: String,

    /** The status of the finding, which is only known if the configuration of the run was applied to the findings. */
    val status: CopyrightFindingStatus? = null,

    /** The license expressions of the license findings that the finding is matched to, after applying curations. */
    val matchedExpressions: List<String>,

    /** The path excludes that match the file of the finding. */
    val pathExcludes: List<PathExclude>
)
