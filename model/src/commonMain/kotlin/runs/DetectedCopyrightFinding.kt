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
package org.eclipse.apoapsis.ortserver.model.runs

import org.eclipse.apoapsis.ortserver.model.runs.repository.PathExclude
import org.eclipse.apoapsis.ortserver.model.runs.scanner.KnownProvenance
import org.eclipse.apoapsis.ortserver.model.runs.scanner.ScannerDetail

/** The status of a copyright finding that ORT assigns to a package or project of an ORT run. */
enum class CopyrightFindingStatus {
    /** ORT matched the finding to at least one license finding. */
    MATCHED,

    /** ORT did not match the finding to a license finding. */
    UNMATCHED,

    /** The statement of the finding is copyright garbage, so ORT ignores the finding. */
    GARBAGE,

    /** The finding is in a file that is matched by a path exclude. */
    EXCLUDED
}

/** The filters for the copyright findings that ORT assigns to the packages and projects of an ORT run. */
data class DetectedCopyrightFilters(
    /**
     * The status of the findings. If empty, findings with any status match. The status is only known if the
     * configuration was applied to the findings, otherwise this filter is ignored.
     */
    val statuses: Set<CopyrightFindingStatus> = emptySet(),

    /** Whether findings of excluded packages and projects match. */
    val includeExcluded: Boolean = true,

    /** The identifier of the package or project of the findings. */
    val identifier: Identifier? = null,

    /**
     * Whether only findings of projects match, or only findings of packages. If null, findings of both match. If a
     * project is also a package of the run, it is a project.
     */
    val isProject: Boolean? = null,

    /** The name of the scanner that created the findings. If null, the findings of all scanners match. */
    val scanner: String? = null,

    /**
     * A single license that the expression of a license finding must contain that the findings are matched to. Like
     * the status, the matches are only known if the configuration was applied, otherwise this filter is ignored.
     */
    val license: String? = null,

    /**
     * The license expression of a license finding that the findings are matched to, after applying license finding
     * curations. It is ignored like the [license] if the configuration was not applied.
     */
    val expression: String? = null
)

/** A copyright finding that ORT assigns to a package or project of an ORT run. */
data class DetectedCopyrightFinding(
    /** The identifier of the package or project. */
    val identifier: Identifier,

    /** The path of the file as ORT reports it for the package or project. */
    val path: String,

    val startLine: Int,
    val endLine: Int,

    /** The SHA-1 checksum of the file, or null if it is not available. */
    val sha1: String?,

    /** The SHA-1-GIT checksum of the file, or null if it is not available. */
    val sha1git: String?,

    /** The package URL of the package, or null for a project. */
    val purl: String?,

    /** The scanner that created the finding. */
    val scanner: ScannerDetail,

    /**
     * The provenance that was scanned, which is a source artifact or a repository at the scanned revision. If the
     * file is part of a sub-repository, this is the sub-repository.
     */
    val provenance: KnownProvenance,

    /** The path of the sub-repository the file is part of, or an empty string for a file of the root repository. */
    val subRepositoryPath: String,

    val statement: String,

    /** The status of the finding, or null if the configuration was not applied to the findings, so it is not known. */
    val status: CopyrightFindingStatus?,

    /**
     * The license expressions of the license findings that ORT matched the finding to, after applying license finding
     * curations.
     */
    val matchedExpressions: List<String>,

    /** The path excludes that match the file of the finding. */
    val pathExcludes: List<PathExclude>
)
