/*
 * Copyright (C) 2023 The ORT Server Authors (See <https://github.com/eclipse-apoapsis/ort-server/blob/main/NOTICE>)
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

package org.eclipse.apoapsis.ortserver.dao.repositories.evaluatorrun

import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.collections.beEmpty
import io.kotest.matchers.collections.shouldBeSingleton
import io.kotest.matchers.nulls.beNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.should
import io.kotest.matchers.shouldBe

import kotlin.time.Clock

import org.eclipse.apoapsis.ortserver.dao.test.DatabaseTestExtension
import org.eclipse.apoapsis.ortserver.dao.transaction
import org.eclipse.apoapsis.ortserver.model.runs.Environment
import org.eclipse.apoapsis.ortserver.model.runs.EvaluatorRun
import org.eclipse.apoapsis.ortserver.utils.test.Integration

import org.jetbrains.exposed.v1.jdbc.selectAll

class DaoEvaluatorRunRepositoryTest : StringSpec({
    tags(Integration)

    val dbExtension = extension(DatabaseTestExtension())

    lateinit var evaluatorRunRepository: DaoEvaluatorRunRepository

    var evaluatorJobId = -1L

    beforeEach {
        evaluatorRunRepository = dbExtension.fixtures.evaluatorRunRepository

        evaluatorJobId = dbExtension.fixtures.evaluatorJob.id
    }

    "create should create an entry in the database" {
        val createdEvaluatorRun = evaluatorRunRepository.create(
            evaluatorJobId = evaluatorJobId,
            startTime = Clock.System.now(),
            endTime = Clock.System.now(),
            environment = environment,
            violations = listOf(dbExtension.fixtures.ruleViolation)
        )

        val dbEntry = evaluatorRunRepository.get(createdEvaluatorRun.id)

        dbEntry shouldBe EvaluatorRun(
            id = createdEvaluatorRun.id,
            evaluatorJobId = evaluatorJobId,
            startTime = createdEvaluatorRun.startTime,
            endTime = createdEvaluatorRun.endTime,
            environment = environment,
            violations = listOf(dbExtension.fixtures.ruleViolation)
        )
    }

    "create should store and deduplicate rule violations without license sources" {
        val violation = dbExtension.fixtures.ruleViolation.copy(licenseSources = emptySet())

        val createdRunIds = List(2) {
            evaluatorRunRepository.create(
                evaluatorJobId = evaluatorJobId,
                startTime = Clock.System.now(),
                endTime = Clock.System.now(),
                environment = environment,
                violations = listOf(violation)
            ).id
        }

        dbExtension.db.transaction {
            RuleViolationsTable.selectAll().map { it[RuleViolationsTable.licenseSources] }
        }.shouldBeSingleton { it should beEmpty() }

        createdRunIds.forEach { id ->
            evaluatorRunRepository.get(id)?.violations.shouldNotBeNull().shouldBeSingleton {
                it.licenseSources should beEmpty()
            }
        }
    }

    "get should return null if evaluator run was not found" {
        evaluatorRunRepository.get(1L) should beNull()
    }

    "get should find an evaluator run by evaluator job id" {
        val createdEvaluatorRun = evaluatorRunRepository.create(
            evaluatorJobId = evaluatorJobId,
            startTime = Clock.System.now(),
            endTime = Clock.System.now(),
            environment = environment,
            violations = listOf(dbExtension.fixtures.ruleViolation)
        )

        evaluatorRunRepository.getByJobId(evaluatorJobId) shouldBe EvaluatorRun(
            id = createdEvaluatorRun.id,
            evaluatorJobId = evaluatorJobId,
            startTime = createdEvaluatorRun.startTime,
            endTime = createdEvaluatorRun.endTime,
            environment = environment,
            violations = listOf(dbExtension.fixtures.ruleViolation)
        )
    }

    "get should not find an evaluator run by non-existing evaluator job id" {
        evaluatorRunRepository.getByJobId(1L) should beNull()
    }
})

private val variables = mapOf(
    "SHELL" to "/bin/bash",
    "TERM" to "xterm-256color"
)

private val environment = Environment(
    ortVersion = "1.0",
    javaVersion = "11.0.16",
    os = "Linux",
    processors = 8,
    maxMemory = 8321499136,
    variables = variables
)
