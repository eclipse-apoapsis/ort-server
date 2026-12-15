/*
 * Copyright (C) 2024 The ORT Server Authors (See <https://github.com/eclipse-apoapsis/ort-server/blob/main/NOTICE>)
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

import type { LinkOptions } from '@tanstack/react-router';
import { flexRender, type RowData } from '@tanstack/react-table';
import React, { Fragment } from 'react';

import { NoResults } from '@/components/data-table/no-results';
import { TableBody, TableCell, TableRow } from '@/components/ui/table';
import type { AppRow } from '@/hooks/use-app-table';

interface DataTableBodyProps<TData extends RowData> {
  rows: AppRow<TData>[];
  renderSubComponent?: (props: { row: AppRow<TData> }) => React.ReactElement;
  columnSizing?: Record<string, number>;
  columnCount: number;
  /** What to say about an empty collection, when no filter is active. */
  noResultsContent?: React.ReactNode;
  filtersActive?: boolean;
  clearFiltersOptions?: LinkOptions;
}

export function DataTableBody<TData extends RowData>({
  rows,
  renderSubComponent,
  columnSizing,
  columnCount,
  noResultsContent,
  filtersActive = false,
  clearFiltersOptions,
}: DataTableBodyProps<TData>) {
  // The rows keep their identity when a row is expanded or a column is hidden;
  // only their methods return the new state. React Compiler would reuse what
  // was rendered from them as long as the props stay the same and show
  // outdated rows, so this component must not be compiled.
  'use no memo';

  return (
    <TableBody>
      {rows.length ? (
        rows.map((row) => (
          <Fragment key={row.id}>
            <TableRow
              className={
                row.getIsExpanded() && renderSubComponent
                  ? 'border-0'
                  : undefined
              }
            >
              {row.getVisibleCells().map((cell) => (
                <TableCell
                  key={cell.id}
                  style={{
                    width:
                      columnSizing?.[cell.column.id] ?? cell.column.getSize(),
                    minWidth: cell.column.columnDef.minSize,
                  }}
                >
                  {flexRender(cell.column.columnDef.cell, cell.getContext())}
                </TableCell>
              ))}
            </TableRow>
            {row.getIsExpanded() && renderSubComponent && (
              <TableRow>
                <TableCell colSpan={row.getVisibleCells().length}>
                  {renderSubComponent({ row })}
                </TableCell>
              </TableRow>
            )}
          </Fragment>
        ))
      ) : (
        <TableRow>
          <TableCell colSpan={columnCount || 1} className='h-24 text-center'>
            <NoResults
              filtersActive={filtersActive}
              clearFiltersOptions={clearFiltersOptions}
            >
              {noResultsContent}
            </NoResults>
          </TableCell>
        </TableRow>
      )}
    </TableBody>
  );
}
