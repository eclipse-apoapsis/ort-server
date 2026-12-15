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

package org.eclipse.apoapsis.ortserver.services.utils

import org.eclipse.apoapsis.ortserver.model.util.OrderDirection

import org.jetbrains.exposed.v1.core.SortOrder

/** Convert this [OrderDirection] constant to the corresponding [SortOrder]. */
fun OrderDirection.toSortOrder(): SortOrder =
    when (this) {
        OrderDirection.ASCENDING -> SortOrder.ASC
        OrderDirection.DESCENDING -> SortOrder.DESC
    }

/**
 * Convert this [OrderDirection] constant to the corresponding [SortOrder] that sorts null values last, independent of
 * the direction.
 */
fun OrderDirection.toSortOrderWithNullsLast(): SortOrder =
    when (this) {
        OrderDirection.ASCENDING -> SortOrder.ASC_NULLS_LAST
        OrderDirection.DESCENDING -> SortOrder.DESC_NULLS_LAST
    }
