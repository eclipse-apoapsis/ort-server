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

import org.eclipse.apoapsis.ortserver.dao.queries.ortrun.ResolvedFileFindings
import org.eclipse.apoapsis.ortserver.model.runs.Identifier
import org.eclipse.apoapsis.ortserver.model.runs.NotChosenLicense
import org.eclipse.apoapsis.ortserver.model.runs.ResolvedFinding
import org.eclipse.apoapsis.ortserver.model.runs.ResolvedFindingConfigurations
import org.eclipse.apoapsis.ortserver.model.runs.ResolvedLicenses
import org.eclipse.apoapsis.ortserver.model.runs.repository.LicenseFindingCuration
import org.eclipse.apoapsis.ortserver.model.runs.repository.PathExclude

import org.ossreviewtoolkit.model.CopyrightFinding as OrtCopyrightFinding
import org.ossreviewtoolkit.model.LicenseFinding as OrtLicenseFinding
import org.ossreviewtoolkit.model.config.CopyrightGarbage
import org.ossreviewtoolkit.model.config.LicenseFilePatterns
import org.ossreviewtoolkit.model.licenses.Findings
import org.ossreviewtoolkit.model.licenses.LicenseInfoProvider
import org.ossreviewtoolkit.model.utils.FindingCurationMatcher
import org.ossreviewtoolkit.model.utils.FindingsMatcher
import org.ossreviewtoolkit.model.utils.PathLicenseMatcher
import org.ossreviewtoolkit.model.utils.prependPath

/**
 * Resolve how ORT applies the configuration of an ORT run to the findings of the given resolved [files] of the run,
 * and which licenses of the [resolvedLicenses] of the packages and projects were not chosen because of a license
 * choice. Packages and projects the configuration does not apply to are not contained in the result.
 *
 * The findings with the license finding curations and path excludes that apply to them are taken from the
 * [licenseInfoProvider], which must be the one used to resolve the license information of the run, so that the
 * package configurations of the run are used for packages, and the repository configuration for projects. The
 * [copyrightGarbage] and [licenseFilePatterns] must be those of the license info resolver of the run as well.
 *
 * TODO: The license finding curations, path excludes and copyright findings are resolved with the same functions and
 *       in the same way as by the private function `resolveLocations()` of ORT's `LicenseInfoResolver`. This is
 *       required, because the `ResolvedLicenseInfo` created by ORT does not contain the removed findings, the curated
 *       license expression and all curations of a finding, and the license findings a copyright finding is matched to.
 *       Use the `ResolvedLicenseInfo` instead once it provides these.
 *
 * The findings of the provider do not have IDs, and the scan results of different scanners are not distinguished by
 * it. They are therefore mapped to the stored findings of the same file that are equal, so if multiple scanners
 * created an equal finding for a file, they are treated the same.
 */
fun resolveFindingConfigurations(
    licenseInfoProvider: LicenseInfoProvider,
    copyrightGarbage: CopyrightGarbage,
    files: Collection<ResolvedFileFindings>,
    resolvedLicenses: Collection<ResolvedLicenses>,
    licenseFilePatterns: LicenseFilePatterns = LicenseFilePatterns.DEFAULT
): List<ResolvedFindingConfigurations> {
    val findingsMatcher = FindingsMatcher(PathLicenseMatcher(licenseFilePatterns))
    val builders = mutableMapOf<Identifier, ResolvedFindingConfigurationsBuilder>()

    files.groupBy { it.identifier }.forEach { (identifier, identifierFiles) ->
        val builder = ResolvedFindingConfigurationsBuilder(identifierFiles)

        licenseInfoProvider.get(identifier.mapToOrt()).detectedLicenseInfo.findings.forEach { findings ->
            builder.addFindings(findings, copyrightGarbage, findingsMatcher)
        }

        builders[identifier] = builder
    }

    resolvedLicenses.forEach { licenses ->
        val notChosenLicenses = licenses.getNotChosenLicenses()

        if (notChosenLicenses.isNotEmpty()) {
            builders.getOrPut(licenses.identifier) { ResolvedFindingConfigurationsBuilder(emptyList()) }
                .notChosenLicenses += notChosenLicenses
        }
    }

    return builders.mapNotNull { (identifier, builder) -> builder.build(identifier) }
}

/**
 * Return the single licenses that are not part of the effective license because of a license choice, with the license
 * choice that removed them. These are the single licenses of the license that the effective license is determined
 * from, which is the concluded license if there is one, and otherwise the declared and detected licenses, that are
 * not contained in the effective license. A license is assigned to the first applied license choice that could have
 * removed it.
 */
internal fun ResolvedLicenses.getNotChosenLicenses(): Set<NotChosenLicense> {
    val effectiveLicenses = effectiveLicense?.toSingleLicenses()
    if (appliedLicenseChoices.isEmpty() || effectiveLicenses == null) return emptySet()

    val licenses = concludedLicense?.toSingleLicenses()
        ?: listOfNotNull(declaredLicense, detectedLicense).flatMapTo(mutableSetOf()) { it.toSingleLicenses() }

    val remainingLicenses = (licenses - effectiveLicenses).toMutableSet()

    return appliedLicenseChoices.flatMapTo(mutableSetOf()) { appliedChoice ->
        val licenseChoice = appliedChoice.licenseChoice
        val givenLicenses = licenseChoice.given?.toSingleLicenses() ?: remainingLicenses
        val removedLicenses = givenLicenses.intersect(remainingLicenses) - licenseChoice.choice.toSingleLicenses()

        remainingLicenses -= removedLicenses

        removedLicenses.map { NotChosenLicense(it, licenseChoice.given, licenseChoice.choice) }
    }
}

/**
 * A builder to collect how the configuration of an ORT run applies to the findings of the resolved [files] of a
 * package or project.
 */
private class ResolvedFindingConfigurationsBuilder(files: Collection<ResolvedFileFindings>) {
    /** The stored license findings by the equal ORT findings. */
    private val licenseFindings = mutableMapOf<OrtLicenseFinding, MutableSet<ResolvedFinding>>()

    /** The stored copyright findings by the equal ORT findings. */
    private val copyrightFindings = mutableMapOf<OrtCopyrightFinding, MutableSet<ResolvedFinding>>()

    private val licenseFindingCurations = mutableMapOf<ResolvedFinding, LicenseFindingCuration>()
    private val pathExcludes = mutableMapOf<String, MutableSet<PathExclude>>()
    private val copyrightFindingMatches = mutableMapOf<ResolvedFinding, MutableSet<ResolvedFinding>>()
    private val garbageCopyrightFindings = mutableSetOf<ResolvedFinding>()

    val notChosenLicenses = mutableSetOf<NotChosenLicense>()

    init {
        files.forEach { file ->
            file.licenseFindings.forEach { (id, finding) ->
                licenseFindings.getOrPut(finding.mapToOrt()) { mutableSetOf() } += ResolvedFinding(file.path, id)
            }

            file.copyrightFindings.forEach { (id, finding) ->
                copyrightFindings.getOrPut(finding.mapToOrt()) { mutableSetOf() } += ResolvedFinding(file.path, id)
            }
        }
    }

    /**
     * Add the given [findings] of a scan result as ORT provides them for the package or project, with the license
     * finding curations and path excludes that apply to them. Findings that are not stored are ignored.
     */
    fun addFindings(findings: Findings, copyrightGarbage: CopyrightGarbage, findingsMatcher: FindingsMatcher) {
        val curationMatcher = FindingCurationMatcher()
        val paths = findings.licenses.mapTo(mutableSetOf()) { it.location.path } +
            findings.copyrights.map { it.location.path }

        paths.forEach { path ->
            val matchingPathExcludes = findings.pathExcludes.filter {
                it.matches(path.prependPath(findings.relativeFindingsPath))
            }

            if (matchingPathExcludes.isNotEmpty()) {
                pathExcludes.getOrPut(path) { mutableSetOf() } += matchingPathExcludes.map { it.mapToModel() }
            }
        }

        val (garbage, copyrights) = findings.copyrights.partition { it.statement in copyrightGarbage }
        garbage.forEach { garbageCopyrightFindings += copyrightFindings[it].orEmpty() }

        // Findings without a matching curation are not part of the original findings of a curation result. Collect
        // them to recognize a curated finding that is equal to such a finding.
        val uncuratedFindings = findings.licenses.filterTo(mutableSetOf()) { finding ->
            findings.licenseFindingCurations.none {
                curationMatcher.matches(finding, it, findings.relativeFindingsPath)
            }
        }

        val curationResults = curationMatcher.applyAll(
            findings.licenses,
            findings.licenseFindingCurations,
            findings.relativeFindingsPath
        )

        // The stored findings that a curated or unchanged finding was created from.
        val originalFindings = mutableMapOf<OrtLicenseFinding, Set<ResolvedFinding>>()

        curationResults.forEach { result ->
            result.originalFindings.forEach { (originalFinding, curation) ->
                licenseFindings[originalFinding].orEmpty().forEach {
                    licenseFindingCurations[it] = curation.mapToModel()
                }
            }

            result.curatedFinding?.also { curatedFinding ->
                val findingsOfResult = result.originalFindings.map { it.first } +
                    listOfNotNull(curatedFinding.takeIf { it in uncuratedFindings })

                originalFindings[curatedFinding] = findingsOfResult.flatMapTo(mutableSetOf()) {
                    licenseFindings[it].orEmpty()
                }
            }
        }

        val matchResult = findingsMatcher.match(originalFindings.keys, copyrights.toSet())

        matchResult.matchedFindings.forEach { (licenseFinding, matchedCopyrights) ->
            val matchedLicenseFindings = originalFindings[licenseFinding].orEmpty()

            if (matchedLicenseFindings.isNotEmpty()) {
                matchedCopyrights.flatMap { copyrightFindings[it].orEmpty() }.forEach {
                    copyrightFindingMatches.getOrPut(it) { mutableSetOf() } += matchedLicenseFindings
                }
            }
        }
    }

    /** Return the collected configurations for the given [identifier], or null if there are none. */
    fun build(identifier: Identifier): ResolvedFindingConfigurations? =
        ResolvedFindingConfigurations(
            identifier = identifier,
            licenseFindingCurations = licenseFindingCurations,
            pathExcludes = pathExcludes,
            copyrightFindingMatches = copyrightFindingMatches,
            garbageCopyrightFindings = garbageCopyrightFindings,
            notChosenLicenses = notChosenLicenses
        ).takeUnless { it == ResolvedFindingConfigurations(identifier) }
}
