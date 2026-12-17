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

/**
 * A file of a package or project of an ORT run with the license and copyright findings that ORT assigns to it. ORT
 * merges the scan results of sub-repositories into the scan result of the root repository, and removes findings
 * outside of the VCS path of the package or project, and findings in ignored paths. Only files with at least one
 * finding are resolved.
 */
data class ResolvedFile(
    /** The identifier of the package or project. */
    val identifier: Identifier,

    /** The path of the sub-repository the file is part of, or an empty string for a file of the root repository. */
    val subRepositoryPath: String,

    /** The path of the file as ORT reports it for the package or project, which includes the [subRepositoryPath]. */
    val path: String,

    /** The SHA-1 checksum of the file, or null if it is not available. */
    val sha1: String?,

    /**
     * The SHA-1-GIT checksum of the file, which is the ID of the Git blob and part of the SWHID of the file, or null
     * if it is not available.
     */
    val sha1git: String?,

    /** The license findings assigned to the file. */
    val licenseFindings: Set<ResolvedFileFinding>,

    /** The copyright findings assigned to the file. */
    val copyrightFindings: Set<ResolvedFileFinding>
)

/** A stored license or copyright finding that ORT assigns to a file. */
data class ResolvedFileFinding(
    /** The database ID of the finding. */
    val findingId: Long,

    /**
     * The database ID of the scan result the finding comes from. It tells which scanner created the finding and which
     * provenance was scanned.
     */
    val scanResultId: Long
)
