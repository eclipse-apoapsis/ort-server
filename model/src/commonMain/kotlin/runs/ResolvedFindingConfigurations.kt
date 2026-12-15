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

/**
 * How ORT applies the configuration of an ORT run to the findings that it assigns to a package or project, see
 * [ResolvedFile]. Only findings and files the configuration applies to are contained.
 */
data class ResolvedFindingConfigurations(
    /** The identifier of the package or project. */
    val identifier: Identifier,

    /**
     * The license finding curations that ORT applied to license findings. The concluded license of a curation is the
     * curated license of the finding, and the finding is removed if it is NONE. ORT applies at most one curation to a
     * finding.
     */
    val licenseFindingCurations: Map<ResolvedFinding, LicenseFindingCuration> = emptyMap(),

    /** The path excludes that match files, by the path of the file. All findings of these files are excluded. */
    val pathExcludes: Map<String, Set<PathExclude>> = emptyMap(),

    /**
     * The license findings that ORT matched copyright findings to. The license findings can belong to another file,
     * as ORT matches otherwise unmatched copyright findings to the findings of root license files. Copyright findings
     * that are neither contained here nor in [garbageCopyrightFindings] are unmatched.
     */
    val copyrightFindingMatches: Map<ResolvedFinding, Set<ResolvedFinding>> = emptyMap(),

    /** The copyright findings whose statement is copyright garbage. ORT does not match them to license findings. */
    val garbageCopyrightFindings: Set<ResolvedFinding> = emptySet(),

    /** The single licenses that are not part of the effective license because of a license choice. */
    val notChosenLicenses: Set<NotChosenLicense> = emptySet()
)

/** A license or copyright finding that ORT assigns to a file of a package or project. */
data class ResolvedFinding(
    /** The path of the [ResolvedFile] the finding is assigned to. */
    val path: String,

    /** The database ID of the finding. */
    val findingId: Long
)

/** A single license that is not part of the effective license of a package or project because of a license choice. */
data class NotChosenLicense(
    /** The single license that was not chosen. */
    val license: String,

    /**
     * The license expression that the license choice was applied to, or null if it was applied to the complete license
     * expression.
     */
    val given: String?,

    /** The license expression that was chosen instead. */
    val choice: String
)
