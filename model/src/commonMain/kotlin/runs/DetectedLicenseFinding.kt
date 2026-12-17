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

import org.eclipse.apoapsis.ortserver.model.runs.repository.LicenseFindingCuration
import org.eclipse.apoapsis.ortserver.model.runs.repository.PathExclude
import org.eclipse.apoapsis.ortserver.model.runs.scanner.KnownProvenance
import org.eclipse.apoapsis.ortserver.model.runs.scanner.ScannerDetail

/** A license finding that ORT assigns to a package or project of an ORT run. */
data class DetectedLicenseFinding(
    /** The identifier of the package or project. */
    val identifier: Identifier,

    /** The path of the file as ORT reports it for the package or project. */
    val path: String,

    val startLine: Int,
    val endLine: Int,
    val score: Float?,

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

    /**
     * The [licenses] that are not part of the effective license of the package or project because of a license
     * choice. It is empty if the finding is excluded or removed.
     */
    val notChosenLicenses: List<String>,

    /** The license finding curation that ORT applied to the finding, if any. */
    val curation: LicenseFindingCuration?,

    /** The path excludes that match the file of the finding. */
    val pathExcludes: List<PathExclude>
)
