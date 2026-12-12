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

import kotlin.time.Clock

import org.eclipse.apoapsis.ortserver.model.Severity
import org.eclipse.apoapsis.ortserver.model.runs.AppliedLicenseChoice
import org.eclipse.apoapsis.ortserver.model.runs.Issue
import org.eclipse.apoapsis.ortserver.model.runs.LicenseChoiceSource
import org.eclipse.apoapsis.ortserver.model.runs.ResolvedLicenses

import org.ossreviewtoolkit.model.Identifier as OrtIdentifier
import org.ossreviewtoolkit.model.LicenseSource
import org.ossreviewtoolkit.model.OrtResult
import org.ossreviewtoolkit.model.licenses.LicenseInfoResolver
import org.ossreviewtoolkit.model.licenses.LicenseView
import org.ossreviewtoolkit.model.licenses.ResolvedLicenseInfo
import org.ossreviewtoolkit.utils.spdxexpression.SpdxCompoundExpression
import org.ossreviewtoolkit.utils.spdxexpression.SpdxExpression
import org.ossreviewtoolkit.utils.spdxexpression.SpdxOperator

import org.slf4j.LoggerFactory

private val logger = LoggerFactory.getLogger("ResolvedLicenseMappings")

/**
 * The maximum number of valid choices of a license expression up to which ORT functions that compute all valid choices
 * of the expression are used, which are simplifying the expression and applying license choices to it. The number of
 * valid choices grows exponentially with the number of choices that are combined with AND, for example, an expression
 * like "(A1 OR B1) AND (A2 OR B2) AND ... AND (A14 OR B14)" has 2^14 valid choices. Computing them took 5.5 minutes for
 * this expression, and would take hours for slightly larger ones, which would block the worker. Such expressions are
 * rare, but can be the result of combining many different license findings of a package.
 */
private const val MAX_CHOICES = 256

/**
 * Resolve the license information of all packages and projects of this [OrtResult] with the given
 * [licenseInfoResolver], which should use the package configurations of the ORT run. Excluded packages and projects are
 * included.
 *
 * The effective license is determined like by ORT's evaluator rules and most of its reporters, including the WebApp
 * reporter: Detected licenses that are only found in excluded paths are removed, the concluded license is used if
 * there is one, otherwise the declared and detected licenses, and the license choices for the package or project and
 * then those for the whole repository are applied. The license choices that were applied are returned with the package
 * or project.
 *
 * The concluded, declared, and detected licenses are returned as one expression each, so that the operators of the
 * original expressions are kept. All expressions are [normalized][normalizeLicense]. Projects have no concluded
 * license, and for their detected licenses ORT uses the license finding curations and path excludes of the repository
 * configuration instead of a package configuration.
 *
 * If license choices are configured, but the license expression of a package or project offers more than
 * [MAX_CHOICES] valid choices, its effective license is null and no license choices are returned, as applying the
 * license choices could block the worker for hours. The concluded, declared, and detected licenses are still returned,
 * and an issue with the given [issueSource] is created for the package or project, so that users can see why the
 * effective license is missing.
 */
fun OrtResult.resolveLicenses(licenseInfoResolver: LicenseInfoResolver, issueSource: String): ResolvedLicensesResult {
    val licenseView = LicenseView.CONCLUDED_OR_DECLARED_AND_DETECTED
    val repositoryLicenseChoices = getRepositoryLicenseChoices()
    val issues = mutableListOf<Issue>()

    /** Resolve the licenses of the package or project with the given [id], which is called [itemName] in messages. */
    fun resolve(id: OrtIdentifier, itemName: String): ResolvedLicenses {
        val packageLicenseChoices = getPackageLicenseChoices(id)
        val resolvedLicenseInfo = licenseInfoResolver.resolveLicenseInfo(id).filterExcluded()

        // To apply license choices, ORT computes all valid choices of the license expression without any limit. Only
        // apply them if this can be done in reasonable time, see MAX_CHOICES. Without license choices, ORT does not
        // compute the valid choices, so the effective license can always be determined.
        val hasLicenseChoices = packageLicenseChoices.isNotEmpty() || repositoryLicenseChoices.isNotEmpty()
        val exceedsMaxChoices = hasLicenseChoices &&
            resolvedLicenseInfo.filter(licenseView, filterSources = true).toExpression()
                ?.exceedsMaxChoices() == true

        val (effectiveLicense, appliedLicenseChoices) = if (exceedsMaxChoices) {
            // The effective license is not determined at all, as it would be wrong without the license choices.
            logger.warn(
                "Not determining the effective license of {} '{}', as its license offers too many choices to apply " +
                    "the license choices in reasonable time.",
                itemName,
                id.toCoordinates()
            )

            issues += Issue(
                timestamp = Clock.System.now(),
                source = issueSource,
                message = "The effective license was not determined, as the license of the $itemName offers more " +
                    "than $MAX_CHOICES choices, which are too many to apply the license choices in reasonable time.",
                severity = Severity.WARNING,
                identifier = id.mapToModel()
            )

            null to emptyList()
        } else {
            resolvedLicenseInfo.effectiveLicenseAndAppliedChoices(
                licenseView,
                packageLicenseChoices,
                repositoryLicenseChoices
            )
        }

        return ResolvedLicenses(
            identifier = id.mapToModel(),
            concludedLicense = resolvedLicenseInfo.getLicense(LicenseSource.CONCLUDED),
            declaredLicense = resolvedLicenseInfo.getLicense(LicenseSource.DECLARED),
            detectedLicense = resolvedLicenseInfo.getLicense(LicenseSource.DETECTED),
            effectiveLicense = effectiveLicense?.let(::normalizeLicense),
            appliedLicenseChoices = appliedLicenseChoices.map { licenseChoice ->
                // Package license choices are applied first, so a choice that is configured for both was applied as a
                // package license choice.
                val source = if (licenseChoice in packageLicenseChoices) {
                    LicenseChoiceSource.PACKAGE
                } else {
                    LicenseChoiceSource.REPOSITORY
                }

                AppliedLicenseChoice(licenseChoice.mapToModel(), source)
            }
        )
    }

    val packageLicenses = getPackages().map { resolve(it.metadata.id, "package") }
    val projectLicenses = getProjects().map { resolve(it.id, "project") }

    return ResolvedLicensesResult(packageLicenses, projectLicenses, issues)
}

/** The result of [resolveLicenses]. */
data class ResolvedLicensesResult(
    /** The license information of the packages. */
    val packageLicenses: List<ResolvedLicenses>,

    /** The license information of the projects. */
    val projectLicenses: List<ResolvedLicenses>,

    /** The issues for packages and projects whose license information could not be resolved completely. */
    val issues: List<Issue>
)

/**
 * Return the conjunction of the distinct original expressions of all licenses from the given [source] as a
 * [normalized][normalizeLicense] string, or null if there are no licenses from this source.
 */
private fun ResolvedLicenseInfo.getLicense(source: LicenseSource): String? {
    // Deduplicate by the string representation, as the equality of SPDX expressions is expensive to compute.
    val expressions = licenses.flatMap { resolvedLicense ->
        resolvedLicense.originalExpressions.filter { it.source == source }.map { it.expression }
    }.distinctBy { it.toString() }

    val expression = when (expressions.size) {
        0 -> null
        1 -> expressions.single()
        else -> SpdxCompoundExpression(SpdxOperator.AND, expressions)
    }

    return expression?.let(::normalizeLicense)
}

/**
 * Normalize the given license [expression] to a string: Simplify it, so that for example redundant licenses like in
 * "MIT AND MIT" are removed, and sort it. Expressions that offer too many choices to simplify them in reasonable time
 * are only sorted.
 */
internal fun normalizeLicense(expression: SpdxExpression): String {
    val simplified = if (expression.exceedsMaxChoices()) expression else expression.simplify()

    return simplified.sorted().toString()
}

/**
 * Return true if this expression may offer more than [MAX_CHOICES] valid choices, so that they cannot be computed in
 * reasonable time.
 */
private fun SpdxExpression.exceedsMaxChoices(): Boolean = getMaxChoiceCount() > MAX_CHOICES

/**
 * Return an upper bound for the number of valid choices of this expression, which is cheap to compute in contrast to
 * the valid choices themselves. The result is capped above [MAX_CHOICES] to prevent an overflow.
 */
private fun SpdxExpression.getMaxChoiceCount(): Int {
    if (this !is SpdxCompoundExpression) return 1

    val limit = MAX_CHOICES + 1
    val counts = children.map { it.getMaxChoiceCount() }

    return when (operator) {
        SpdxOperator.AND -> counts.fold(1) { acc, childCount -> (acc * childCount).coerceAtMost(limit) }
        SpdxOperator.OR -> counts.fold(0) { acc, childCount -> (acc + childCount).coerceAtMost(limit) }
    }
}
