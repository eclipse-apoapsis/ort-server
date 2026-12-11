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

package org.eclipse.apoapsis.ortserver.model.runs

import kotlin.time.Instant

import org.eclipse.apoapsis.ortserver.model.SourceCodeOrigin
import org.eclipse.apoapsis.ortserver.model.util.FilterOperatorAndValue

/** A software package, i.e. a dependency of a project, with the metadata determined by the analyzer. */
data class Package(
    /** The unique identifier of the package. */
    val identifier: Identifier,

    /** An additional identifier of the package in [package URL syntax](https://github.com/package-url/purl-spec). */
    val purl: String,

    /** An optional additional identifier of the package in [CPE syntax](https://cpe.mitre.org/specification/). */
    val cpe: String? = null,

    /** The authors declared for the package. */
    val authors: Set<String>,

    /**
     * The licenses declared for the package. These do not necessarily match the licenses detected by a scanner, so both
     * need to be considered.
     */
    val declaredLicenses: Set<String>,

    /** The result of processing the [declaredLicenses] into an SPDX expression. */
    val processedDeclaredLicense: ProcessedDeclaredLicense,

    /**
     * The license concluded for the package as an SPDX expression, or null if no license was concluded. It is set by
     * package curations and overrides the declared and detected licenses.
     */
    val concludedLicense: String? = null,

    /** The description of the package, as provided by the package manager. */
    val description: String,

    /** The URL of the homepage of the package. */
    val homepageUrl: String,

    /** The remote artifact from which the binary package can be downloaded. */
    val binaryArtifact: RemoteArtifact,

    /** The remote artifact from which the source package can be downloaded. */
    val sourceArtifact: RemoteArtifact,

    /** The time when the package was published, or null if it is unknown. */
    val publishedAt: Instant? = null,

    /** The VCS information as defined in the metadata of the package. */
    val vcs: VcsInfo,

    /**
     * The VCS information in normalized form. It is derived from [vcs], guessed from other metadata if [vcs] is
     * incomplete, or empty.
     */
    val vcsProcessed: VcsInfo,

    /**
     * Whether the package consists of metadata only, like Maven BOM artifacts, which only define constraints for the
     * versions of dependencies.
     */
    val isMetadataOnly: Boolean = false,

    /** Whether the source code of the package was modified compared to the original source code, e.g. in a fork. */
    val isModified: Boolean = false,

    /**
     * The origins of the source code to consider for the package, in the order of priority, or null to use the
     * configured default.
     */
    val sourceCodeOrigins: List<SourceCodeOrigin>? = null,

    /** User-defined labels of the package, which can be used e.g. in evaluator rules or reporter templates. */
    val labels: Map<String, String> = emptyMap()
)

/** Object containing values to filter a packages listing with. */
data class PackageFilters(
    /** Substring or exact filter for the full identifier. Null if not set. */
    val identifier: FilterOperatorAndValue<String>? = null,

    /** Substring filter for purl. Null if not set. */
    val purl: FilterOperatorAndValue<String>? = null,

    /** Set of declared license values to filter with. Null if not set. */
    val declaredLicense: FilterOperatorAndValue<Set<String>>? = null,

    /** Filter by dependency type. True = direct, false = transitive, null = all. */
    val isDirectDependency: Boolean? = null,

    /** Filter by excluded status. True = excluded, false = not excluded, null = all. */
    val excluded: Boolean? = null
)
