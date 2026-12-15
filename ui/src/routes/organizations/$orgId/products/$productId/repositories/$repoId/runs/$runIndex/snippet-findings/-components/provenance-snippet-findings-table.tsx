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

import { useQuery } from '@tanstack/react-query';
import { useNavigate, useSearch } from '@tanstack/react-router';
import { ExpandedState } from '@tanstack/react-table';
import { ChevronDown, ChevronUp } from 'lucide-react';
import { useState } from 'react';

import { SnippetFinding, SnippetFindingProvenance } from '@/api';
import { getRunProvenanceSnippetFindingsOptions } from '@/api/@tanstack/react-query.gen';
import { BreakableString } from '@/components/breakable-string';
import { DataTable } from '@/components/data-table/data-table';
import { HelpHeader } from '@/components/help/help-header';
import { LoadError } from '@/components/load-error';
import { LoadingIndicator } from '@/components/loading-indicator';
import { Button } from '@/components/ui/button';
import {
  convertToBackendSorting,
  EMPTY_SORTING_STATE,
  updateColumnSorting,
} from '@/helpers/handle-multisort';
import {
  createAppColumnHelper,
  selectNoTableState,
  useAppTable,
} from '@/hooks/use-app-table';
import { formatLineRange } from '@/lib/utils';
import { SnippetFindingSnippetsTable } from './snippet-finding-snippets-table';

const findingColumnHelper = createAppColumnHelper<SnippetFinding>();
const defaultPageSize = 10;
const snippetFindingsRoutePath =
  '/organizations/$orgId/products/$productId/repositories/$repoId/runs/$runIndex/snippet-findings/';

type ProvenanceSnippetFindingsTableProps = {
  runId: number;
  provenance: SnippetFindingProvenance;
};

export const ProvenanceSnippetFindingsTable = ({
  runId,
  provenance,
}: ProvenanceSnippetFindingsTableProps) => {
  const search = useSearch({ from: snippetFindingsRoutePath });
  const navigate = useNavigate({ from: snippetFindingsRoutePath });
  const findingsPageIndex = search.findingsPage ? search.findingsPage - 1 : 0;
  const findingsPageSize = search.findingsPageSize || defaultPageSize;
  const [expanded, setExpanded] = useState<ExpandedState>({});

  const {
    data: findings,
    isPending,
    isError,
    error,
  } = useQuery({
    ...getRunProvenanceSnippetFindingsOptions({
      path: {
        runId,
        provenanceId: provenance.id,
      },
      query: {
        limit: findingsPageSize,
        offset: findingsPageIndex * findingsPageSize,
        sort: convertToBackendSorting(search.findingsSortBy),
      },
    }),
  });

  const findingColumns = findingColumnHelper.columns([
    findingColumnHelper.display({
      id: 'details',
      header: 'Details',
      meta: {
        widthPercentage: 8,
      },
      cell: function CellComponent({ row }) {
        return row.getCanExpand() ? (
          <Button
            variant='outline'
            size='sm'
            onClick={() => {
              const isOpening = !row.getIsExpanded();

              setExpanded(isOpening ? { [row.id]: true } : {});
              navigate({
                search: {
                  ...search,
                  snippetsPage: 1,
                },
                replace: true,
              });
            }}
            style={{ cursor: 'pointer' }}
          >
            {row.getIsExpanded() ? (
              <ChevronUp className='h-4 w-4' />
            ) : (
              <ChevronDown className='h-4 w-4' />
            )}
          </Button>
        ) : null;
      },
    }),
    findingColumnHelper.accessor('path', {
      id: 'path',
      header: () => <HelpHeader title='Path' topic='snippet-findings#path' />,
      cell: ({ row }) => <BreakableString text={row.original.path} />,
      meta: {
        isGrow: true,
      },
    }),
    findingColumnHelper.accessor('startLine', {
      id: 'startLine',
      header: () => <HelpHeader title='Lines' topic='snippet-findings#lines' />,
      enableSorting: false,
      cell: ({ row }) =>
        formatLineRange(row.original.startLine, row.original.endLine),
      // Wide enough for the title and the help button of the header.
      minSize: 120,
      meta: {
        widthPercentage: 10,
      },
    }),
    findingColumnHelper.accessor('snippetCount', {
      id: 'snippetCount',
      header: () => (
        <HelpHeader
          title='Snippet Count'
          topic='snippet-findings#snippet-count'
        />
      ),
      // Wide enough for the title, the help button and the sort button of the header.
      minSize: 180,
      meta: {
        widthPercentage: 14,
      },
    }),
  ]);

  const findingsTable = useAppTable(
    {
      data: findings?.data || [],
      columns: findingColumns,
      pageCount: Math.ceil(
        (findings?.pagination.totalCount ?? 0) / findingsPageSize
      ),
      state: {
        pagination: {
          pageIndex: findingsPageIndex,
          pageSize: findingsPageSize,
        },
        sorting: search.findingsSortBy ?? EMPTY_SORTING_STATE,
        expanded,
      },
      onExpandedChange: setExpanded,
      getRowCanExpand: () => true,
      manualPagination: true,
    },
    selectNoTableState
  );

  if (isPending) {
    return <LoadingIndicator />;
  }

  if (isError) {
    return <LoadError what='snippet findings' error={error} />;
  }

  return (
    <DataTable
      table={findingsTable}
      className='[&_tbody_tr:first-child]:border-t'
      renderSubComponent={({ row }) => (
        <SnippetFindingSnippetsTable
          runId={runId}
          snippetFindingId={row.original.id}
        />
      )}
      setCurrentPageOptions={(currentPage) => {
        return {
          to: '.',
          search: {
            ...search,
            findingsPage: currentPage,
          },
        };
      }}
      setPageSizeOptions={(size) => {
        return {
          to: '.',
          search: {
            ...search,
            findingsPage: 1,
            findingsPageSize: size,
          },
        };
      }}
      setSortingOptions={(sortBy) => {
        return {
          to: '.',
          search: {
            ...search,
            findingsSortBy: updateColumnSorting(search.findingsSortBy, sortBy),
          },
        };
      }}
    />
  );
};
