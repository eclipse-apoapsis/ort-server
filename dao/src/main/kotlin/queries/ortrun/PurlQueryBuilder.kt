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

package org.eclipse.apoapsis.ortserver.dao.queries.ortrun

import org.eclipse.apoapsis.ortserver.dao.repositories.analyzerjob.AnalyzerJobsTable
import org.eclipse.apoapsis.ortserver.dao.repositories.analyzerrun.AnalyzerRunsTable
import org.eclipse.apoapsis.ortserver.dao.repositories.analyzerrun.PackagesAnalyzerRunsTable
import org.eclipse.apoapsis.ortserver.dao.repositories.analyzerrun.PackagesTable
import org.eclipse.apoapsis.ortserver.dao.repositories.ortrun.OrtRunsTable
import org.eclipse.apoapsis.ortserver.dao.repositories.ortrun.ResolvedPackagesTable
import org.eclipse.apoapsis.ortserver.dao.repositories.repositoryconfiguration.PackageCurationDataTable
import org.eclipse.apoapsis.ortserver.dao.repositories.repositoryconfiguration.PackageCurationsTable
import org.eclipse.apoapsis.ortserver.dao.repositories.resolvedconfiguration.ResolvedConfigurationsTable
import org.eclipse.apoapsis.ortserver.dao.repositories.resolvedconfiguration.ResolvedPackageCurationProvidersTable
import org.eclipse.apoapsis.ortserver.dao.repositories.resolvedconfiguration.ResolvedPackageCurationsTable
import org.eclipse.apoapsis.ortserver.dao.tables.shared.IdentifiersTable
import org.eclipse.apoapsis.ortserver.model.runs.Identifier

import org.jetbrains.exposed.v1.core.Case
import org.jetbrains.exposed.v1.core.CustomFunction
import org.jetbrains.exposed.v1.core.ExpressionWithColumnType
import org.jetbrains.exposed.v1.core.ExpressionWithColumnTypeAlias
import org.jetbrains.exposed.v1.core.JoinType
import org.jetbrains.exposed.v1.core.LongColumnType
import org.jetbrains.exposed.v1.core.QueryAlias
import org.jetbrains.exposed.v1.core.TextColumnType
import org.jetbrains.exposed.v1.core.alias
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.castTo
import org.jetbrains.exposed.v1.core.dao.id.EntityID
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.exists
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.core.innerJoin
import org.jetbrains.exposed.v1.core.isNotNull
import org.jetbrains.exposed.v1.core.isNull
import org.jetbrains.exposed.v1.core.min
import org.jetbrains.exposed.v1.core.notExists
import org.jetbrains.exposed.v1.core.or
import org.jetbrains.exposed.v1.core.plus
import org.jetbrains.exposed.v1.core.stringLiteral
import org.jetbrains.exposed.v1.core.times
import org.jetbrains.exposed.v1.jdbc.select

/** The exclusive upper limit of the rank of a curation within its provider, as ranks are stored as integers. */
private const val CURATION_RANK_LIMIT = 1L shl 31

private class NullablePurlResult(
    val alias: QueryAlias,
    val ortRunId: ExpressionWithColumnTypeAlias<EntityID<Long>>,
    val identifierId: ExpressionWithColumnTypeAlias<EntityID<Long>>,
    val purl: ExpressionWithColumnTypeAlias<String?>
)

class PurlResult(
    val alias: QueryAlias,
    val ortRunId: ExpressionWithColumnTypeAlias<EntityID<Long>>,
    val identifierId: ExpressionWithColumnTypeAlias<EntityID<Long>>,
    val purl: ExpressionWithColumnTypeAlias<String>
)

/**
 * Build a `purl_by_run_identifier` relation keyed by (ort_run_id, identifier_id) for the pairs in [runIdPairs], whose
 * columns are given by [riOrtRunIdCol] and [riIdentifierIdCol].
 *
 * For ORT runs with resolved packages, the PURL is the one of the package with the curations applied by ORT. For older
 * ORT runs, the PURL is determined from the curations of the resolved configuration, see
 * [buildLegacyPurlByRunIdentifier].
 * Identifiers without a PURL, like those of projects, get an empty PURL.
 */
fun buildPurlByRunIdentifier(
    runIdPairs: QueryAlias,
    riOrtRunIdCol: ExpressionWithColumnType<EntityID<Long>>,
    riIdentifierIdCol: ExpressionWithColumnType<EntityID<Long>>
): PurlResult {
    val resolved = buildResolvedPurlByRunIdentifier(runIdPairs, riOrtRunIdCol, riIdentifierIdCol)
    val legacy = buildLegacyPurlByRunIdentifier(runIdPairs, riOrtRunIdCol, riIdentifierIdCol)

    // TODO: Remove the fallback for ORT runs without resolved packages.
    val purl = Case()
        .When(exists(resolvedPackagesOfRun(riOrtRunIdCol)), coalesce(resolved.alias[resolved.purl]))
        .Else(coalesce(legacy.alias[legacy.purl]))
        .alias("purl")
    val outOrtRunId = riOrtRunIdCol.alias("purl_ort_run_id")
    val outIdentifierId = riIdentifierIdCol.alias("purl_identifier_id")

    val query = runIdPairs
        .join(resolved.alias, JoinType.LEFT) {
            (riOrtRunIdCol eq resolved.alias[resolved.ortRunId]) and
                (riIdentifierIdCol eq resolved.alias[resolved.identifierId])
        }
        .join(legacy.alias, JoinType.LEFT) {
            (riOrtRunIdCol eq legacy.alias[legacy.ortRunId]) and
                (riIdentifierIdCol eq legacy.alias[legacy.identifierId])
        }
        .select(outOrtRunId, outIdentifierId, purl)
        .alias("purl_by_run_identifier")

    return PurlResult(query, outOrtRunId, outIdentifierId, purl)
}

/** Return the given nullable [purl], or an empty string if it is null. */
private fun coalesce(purl: ExpressionWithColumnType<String?>): ExpressionWithColumnType<String> =
    CustomFunction("COALESCE", TextColumnType(), purl, stringLiteral(""))

/** Return a query for the resolved packages of the ORT run with the given [ortRunId]. */
private fun resolvedPackagesOfRun(ortRunId: ExpressionWithColumnType<EntityID<Long>>) =
    ResolvedPackagesTable.select(ResolvedPackagesTable.id).where { ResolvedPackagesTable.ortRunId eq ortRunId }

/**
 * Find the PURL of the package with the curations applied by ORT for each (ort_run_id, identifier_id) pair that has a
 * resolved package.
 */
private fun buildResolvedPurlByRunIdentifier(
    runIdPairs: QueryAlias,
    riOrtRunIdCol: ExpressionWithColumnType<EntityID<Long>>,
    riIdentifierIdCol: ExpressionWithColumnType<EntityID<Long>>
): NullablePurlResult {
    val curatedPackages = PackagesTable.alias("curated_packages")
    val rpOrtRunId = riOrtRunIdCol.alias("rp_ort_run_id")
    val rpIdentifierId = riIdentifierIdCol.alias("rp_identifier_id")
    val resolvedPurl = curatedPackages[PackagesTable.purl].alias("resolved_purl")

    val query = ResolvedPackagesTable
        .join(
            curatedPackages,
            JoinType.INNER,
            ResolvedPackagesTable.curatedPackageId,
            curatedPackages[PackagesTable.id]
        )
        .join(runIdPairs, JoinType.INNER) {
            (ResolvedPackagesTable.ortRunId eq riOrtRunIdCol) and
                (ResolvedPackagesTable.identifierId eq riIdentifierIdCol)
        }
        .select(rpOrtRunId, rpIdentifierId, resolvedPurl)
        .alias("resolved_purl_by_run_identifier")

    @Suppress("UNCHECKED_CAST")
    return NullablePurlResult(
        query,
        rpOrtRunId,
        rpIdentifierId,
        resolvedPurl as ExpressionWithColumnTypeAlias<String?>
    )
}

/**
 * Find the PURL for each (ort_run_id, identifier_id) pair of an ORT run without resolved packages. These are ORT runs
 * created before the resolved packages were stored, so the curations of the resolved configuration are applied to the
 * PURLs of the analyzed packages. The curations are matched by their exact identifier, so this differs from ORT for
 * curations that match multiple identifiers, for example by a version range.
 *
 * TODO: Remove the fallback for ORT runs without resolved packages.
 */
private fun buildLegacyPurlByRunIdentifier(
    runIdPairs: QueryAlias,
    riOrtRunIdCol: ExpressionWithColumnType<EntityID<Long>>,
    riIdentifierIdCol: ExpressionWithColumnType<EntityID<Long>>
): NullablePurlResult {
    // Base (uncurated) PURL from analyzer packages.
    val bpOrtRunId = riOrtRunIdCol.alias("bp_ort_run_id")
    val bpIdentifierId = riIdentifierIdCol.alias("bp_identifier_id")
    val basePurlMin = PackagesTable.purl.min().alias("base_purl")

    val basePurl = AnalyzerJobsTable
        .innerJoin(AnalyzerRunsTable)
        .innerJoin(PackagesAnalyzerRunsTable)
        .innerJoin(PackagesTable)
        .join(runIdPairs, JoinType.INNER) {
            (AnalyzerJobsTable.ortRunId eq riOrtRunIdCol) and
                (PackagesTable.identifierId eq riIdentifierIdCol)
        }
        .select(bpOrtRunId, bpIdentifierId, basePurlMin)
        .where { notExists(resolvedPackagesOfRun(AnalyzerJobsTable.ortRunId)) }
        .groupBy(bpOrtRunId, bpIdentifierId)
        .alias("base_purl_by_run_identifier")

    // Curated PURL with the highest priority, see buildCuratedPurlByRunIdentifier().
    val curated = buildCuratedPurlByRunIdentifier(runIdPairs, riOrtRunIdCol, riIdentifierIdCol)

    // Combine: COALESCE(curated, base).
    val purl = CustomFunction<String?>(
        "COALESCE",
        TextColumnType(),
        curated.alias[curated.purl],
        basePurl[basePurlMin]
    ).alias("legacy_purl")
    val outOrtRunId = riOrtRunIdCol.alias("lp_ort_run_id")
    val outIdentifierId = riIdentifierIdCol.alias("lp_identifier_id")

    val query = runIdPairs
        .join(basePurl, JoinType.LEFT) {
            (riOrtRunIdCol eq basePurl[bpOrtRunId]) and
                (riIdentifierIdCol eq basePurl[bpIdentifierId])
        }
        .join(curated.alias, JoinType.LEFT) {
            (riOrtRunIdCol eq curated.alias[curated.ortRunId]) and
                (riIdentifierIdCol eq curated.alias[curated.identifierId])
        }
        .select(outOrtRunId, outIdentifierId, purl)
        .alias("legacy_purl_by_run_identifier")

    return NullablePurlResult(query, outOrtRunId, outIdentifierId, purl)
}

/**
 * Return the PURLs of the packages with the given [identifierIds] in the ORT run with the given [ortRunId], keyed by
 * the identifier ID. Identifiers without a PURL, like those of projects, are not contained in the result. This
 * function must be called in a transaction.
 */
fun getPurlsForIdentifierIds(ortRunId: Long, identifierIds: Collection<Long>): Map<Long, String> {
    if (identifierIds.isEmpty()) return emptyMap()

    val riOrtRunId = OrtRunsTable.id.alias("ri_ort_run_id")
    val riIdentifierId = IdentifiersTable.id.alias("ri_identifier_id")
    val runIdPairs = OrtRunsTable.crossJoin(IdentifiersTable)
        .select(riOrtRunId, riIdentifierId)
        .where { (OrtRunsTable.id eq ortRunId) and (IdentifiersTable.id inList identifierIds.distinct()) }
        .alias("run_identifier_pairs")

    val purls = buildPurlByRunIdentifier(runIdPairs, runIdPairs[riOrtRunId], runIdPairs[riIdentifierId])
    val identifierId = purls.alias[purls.identifierId]
    val purl = purls.alias[purls.purl]

    return purls.alias
        .select(identifierId, purl)
        .mapNotNull { row -> row[purl].takeUnless { it.isEmpty() }?.let { row[identifierId].value to it } }
        .toMap()
}

/**
 * Return the PURLs of all packages in the ORT run with the given [ortRunId], keyed by their identifier. Packages
 * without a PURL are not contained in the result. This function must be called in a transaction.
 */
fun getPurlsForAllPackages(ortRunId: Long): Map<Identifier, String> {
    val riOrtRunId = AnalyzerJobsTable.ortRunId.alias("ri_ort_run_id")
    val riIdentifierId = PackagesTable.identifierId.alias("ri_identifier_id")
    val runIdPairs = AnalyzerJobsTable
        .innerJoin(AnalyzerRunsTable)
        .innerJoin(PackagesAnalyzerRunsTable)
        .innerJoin(PackagesTable)
        .select(riOrtRunId, riIdentifierId)
        .where { AnalyzerJobsTable.ortRunId eq ortRunId }
        .withDistinct()
        .alias("run_identifier_pairs")

    val purls = buildPurlByRunIdentifier(runIdPairs, runIdPairs[riOrtRunId], runIdPairs[riIdentifierId])
    val purl = purls.alias[purls.purl]

    return purls.alias
        .innerJoin(IdentifiersTable, { purls.alias[purls.identifierId] }, { IdentifiersTable.id })
        .select(
            purl,
            IdentifiersTable.type,
            IdentifiersTable.namespace,
            IdentifiersTable.name,
            IdentifiersTable.version
        )
        .mapNotNull { row ->
            row[purl].takeUnless { it.isEmpty() }?.let {
                Identifier(
                    type = row[IdentifiersTable.type],
                    namespace = row[IdentifiersTable.namespace],
                    name = row[IdentifiersTable.name],
                    version = row[IdentifiersTable.version]
                ) to it
            }
        }
        .toMap()
}

/**
 * Return the given [purl], or the given [identifier] if the PURL is missing or empty. Projects have no PURL, so this
 * gives them the identifier, which is also what the UI shows for them in place of a PURL.
 */
fun purlOrIdentifier(
    purl: ExpressionWithColumnType<String>,
    identifier: ExpressionWithColumnType<String>
): ExpressionWithColumnType<String> =
    Case()
        .When(purl.isNull() or (purl eq ""), identifier)
        .Else(purl)

/**
 * Find the highest-priority curated PURL for each (ort_run_id, identifier_id) pair of an ORT run without resolved
 * packages.
 *
 * TODO: Remove the fallback for ORT runs without resolved packages.
 *
 * Curations are prioritized by two independent rank dimensions: the *provider rank*
 * (which curation provider supplied it) and the *curation rank* (ordering within that provider).
 * The correct priority is lexicographic: lowest provider_rank wins first, then lowest
 * curation_rank breaks ties within the same provider.
 *
 * Replace two separate min/filter passes (find min provider_rank, filter, then find
 * min curation_rank within those, filter again) with collapsing both dimensions into a
 * single composite key `provider_rank * 2^31 + curation_rank`. As both ranks are
 * non-negative integers below 2^31, this key preserves the lexicographic ordering
 * exactly (provider_rank is always the dominant term). It is computed as a BIGINT to
 * avoid overflows.
 *
 * With the composite rank, the resolution becomes 3 stages instead of 5:
 * 1. Collect all candidates with their composite rank
 * 2. Find the minimum composite rank per (ort_run_id, identifier_id)
 * 3. Join back once to retrieve the PURL at that rank (with `min()` as a tiebreaker
 *    for the theoretical case of duplicate composite ranks)
 *
 * As a side benefit, fewer subquery stages means fewer plan nodes for PostgreSQL's JIT
 * compiler to process, modestly reducing compilation overhead.
 */
private fun buildCuratedPurlByRunIdentifier(
    runIdPairs: QueryAlias,
    riOrtRunIdCol: ExpressionWithColumnType<EntityID<Long>>,
    riIdentifierIdCol: ExpressionWithColumnType<EntityID<Long>>
): NullablePurlResult {
    // Stage 1: All curated PURL candidates with composite rank.
    val ccOrtRunId = riOrtRunIdCol.alias("cc_ort_run_id")
    val ccIdentifierId = riIdentifierIdCol.alias("cc_identifier_id")
    val providerRank = ResolvedPackageCurationProvidersTable.rank.castTo(LongColumnType())
    val curationRank = ResolvedPackageCurationsTable.rank.castTo(LongColumnType())
    val compositeRank = (providerRank * CURATION_RANK_LIMIT + curationRank).alias("composite_rank")
    val ccPurl = PackageCurationDataTable.purl.alias("cc_purl")

    val candidates = ResolvedConfigurationsTable
        .innerJoin(ResolvedPackageCurationProvidersTable)
        .innerJoin(ResolvedPackageCurationsTable)
        .innerJoin(PackageCurationsTable)
        .innerJoin(PackageCurationDataTable)
        .join(runIdPairs, JoinType.INNER) {
            (ResolvedConfigurationsTable.ortRunId eq riOrtRunIdCol) and
                (PackageCurationsTable.identifierId eq riIdentifierIdCol)
        }
        .select(ccOrtRunId, ccIdentifierId, compositeRank, ccPurl)
        .where {
            PackageCurationDataTable.purl.isNotNull() and
                notExists(resolvedPackagesOfRun(ResolvedConfigurationsTable.ortRunId))
        }
        .alias("curated_candidates")

    // Stage 2: Min composite rank per (ort_run_id, identifier_id).
    val mrOrtRunId = candidates[ccOrtRunId].alias("mr_ort_run_id")
    val mrIdentifierId = candidates[ccIdentifierId].alias("mr_identifier_id")
    val minRank = candidates[compositeRank].min().alias("min_composite_rank")

    val minRanks = candidates
        .select(mrOrtRunId, mrIdentifierId, minRank)
        .groupBy(mrOrtRunId, mrIdentifierId)
        .alias("curated_min_rank")

    // Stage 3: Join back to get PURL at min rank, with min() as tiebreaker.
    val outOrtRunId = candidates[ccOrtRunId].alias("cp_ort_run_id")
    val outIdentifierId = candidates[ccIdentifierId].alias("cp_identifier_id")
    val curatedPurl = candidates[ccPurl].min().alias("curated_purl")

    val query = candidates
        .join(minRanks, JoinType.INNER) {
            (candidates[ccOrtRunId] eq minRanks[mrOrtRunId]) and
                (candidates[ccIdentifierId] eq minRanks[mrIdentifierId]) and
                (candidates[compositeRank] eq minRanks[minRank])
        }
        .select(outOrtRunId, outIdentifierId, curatedPurl)
        .groupBy(outOrtRunId, outIdentifierId)
        .alias("curated_purl_by_run_identifier")

    return NullablePurlResult(query, outOrtRunId, outIdentifierId, curatedPurl)
}
