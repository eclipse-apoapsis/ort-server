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
import { useSearch } from '@tanstack/react-router';

import { SnippetSource } from '@/api';
import { getRunSnippetFindingSnippetsOptions } from '@/api/@tanstack/react-query.gen';
import { BreakableString } from '@/components/breakable-string';
import { CopyToClipboard } from '@/components/copy-to-clipboard';
import { DataTableCards } from '@/components/data-table-cards/data-table-cards';
import { HelpButton } from '@/components/help/help-button';
import { SpdxExpressionBadgeGroup } from '@/components/licenses';
import { LoadingIndicator } from '@/components/loading-indicator';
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
import { toastError } from '@/lib/toast';
import { formatLineRange } from '@/lib/utils';

const snippetColumnHelper = createAppColumnHelper<SnippetSource>();
const defaultPageSize = 10;
const snippetFindingsRoutePath =
  '/organizations/$orgId/products/$productId/repositories/$repoId/runs/$runIndex/snippet-findings/';

type SnippetFindingSnippetsTableProps = {
  runId: number;
  snippetFindingId: number;
};

const isValidRevision = (revision: string | null | undefined) =>
  revision != null && revision !== '' && revision !== '.';

const SnippetProvenance = ({ snippet }: { snippet: SnippetSource }) => {
  if (snippet.artifactUrl) {
    return (
      <a
        href={snippet.artifactUrl}
        target='_blank'
        rel='noopener noreferrer'
        className='text-blue-400 hover:underline'
      >
        <BreakableString text={snippet.artifactUrl} />
      </a>
    );
  }

  if (snippet.vcsUrl) {
    return (
      <div className='flex min-w-0 items-center'>
        <a
          href={snippet.vcsUrl}
          target='_blank'
          rel='noopener noreferrer'
          className='text-blue-400 hover:underline'
        >
          <BreakableString text={snippet.vcsUrl} />
        </a>
        {isValidRevision(snippet.vcsRevision) && (
          <span>&nbsp;({snippet.vcsRevision})</span>
        )}
      </div>
    );
  }

  return <span className='text-muted-foreground'>N/A</span>;
};

const SnippetSourceCard = ({ snippet }: { snippet: SnippetSource }) => {
  return (
    <div className='flex flex-col gap-2'>
      <div className='flex items-start justify-between gap-4'>
        <div className='min-w-0 basis-2/3 text-left font-semibold'>
          <BreakableString text={snippet.purl} />
          <CopyToClipboard
            copyText={snippet.purl}
            className='h-5 px-2 align-middle'
          />
          <HelpButton
            topic='snippet-findings#snippet'
            className='align-middle'
          />
        </div>
        <div className='flex shrink-0 items-center gap-2'>
          <span className='text-muted-foreground text-sm'>Score:</span>
          <span className='font-semibold'>{snippet.score}</span>
          <HelpButton topic='snippet-findings#score' />
        </div>
      </div>

      <div className='flex items-start justify-between gap-4 text-sm'>
        <div className='flex min-w-0 flex-col gap-2'>
          <div className='flex min-w-0 gap-2'>
            <div className='text-muted-foreground shrink-0'>Path:</div>
            <div className='wrap-break-word'>{snippet.path}</div>
          </div>
          <div className='flex gap-2'>
            <div className='text-muted-foreground shrink-0'>Lines:</div>
            <div>{formatLineRange(snippet.startLine, snippet.endLine)}</div>
          </div>
        </div>
        <div className='flex shrink-0 gap-2'>
          <div className='text-muted-foreground shrink-0'>License:</div>
          <SpdxExpressionBadgeGroup expression={snippet.license} />
        </div>
      </div>

      <div className='flex items-center gap-2 text-sm'>
        <div className='text-muted-foreground shrink-0'>Provenance:</div>
        <SnippetProvenance snippet={snippet} />
      </div>
    </div>
  );
};

export const SnippetFindingSnippetsTable = ({
  runId,
  snippetFindingId,
}: SnippetFindingSnippetsTableProps) => {
  const search = useSearch({ from: snippetFindingsRoutePath });
  const snippetsPageIndex = search.snippetsPage ? search.snippetsPage - 1 : 0;
  const snippetsPageSize = search.snippetsPageSize || defaultPageSize;

  const {
    data: snippets,
    isPending,
    isError,
    error,
  } = useQuery({
    ...getRunSnippetFindingSnippetsOptions({
      path: {
        runId,
        snippetFindingId,
      },
      query: {
        limit: snippetsPageSize,
        offset: snippetsPageIndex * snippetsPageSize,
        sort: convertToBackendSorting(search.snippetsSortBy),
      },
    }),
  });

  const snippetColumns = snippetColumnHelper.columns([
    snippetColumnHelper.display({
      id: 'card',
      cell: ({ row }) => <SnippetSourceCard snippet={row.original} />,
    }),
    snippetColumnHelper.accessor('purl', {
      id: 'purl',
      header: 'PURL',
    }),
    snippetColumnHelper.accessor('license', {
      id: 'license',
      header: 'License',
    }),
    snippetColumnHelper.accessor('score', {
      id: 'score',
      header: 'Score',
    }),
  ]);

  const snippetsTable = useAppTable(
    {
      data: snippets?.data || [],
      columns: snippetColumns,
      pageCount: Math.ceil(
        (snippets?.pagination.totalCount ?? 0) / snippetsPageSize
      ),
      state: {
        pagination: {
          pageIndex: snippetsPageIndex,
          pageSize: snippetsPageSize,
        },
        sorting: search.snippetsSortBy ?? EMPTY_SORTING_STATE,
        columnVisibility: {
          purl: false,
          license: false,
          score: false,
        },
      },
      manualPagination: true,
    },
    selectNoTableState
  );

  if (isPending) {
    return <LoadingIndicator />;
  }

  if (isError) {
    toastError('Unable to load data', error);
    return <></>;
  }

  return (
    <DataTableCards
      table={snippetsTable}
      className='space-y-0 [&_tbody_tr:first-child]:border-t [&>div:first-child]:py-0'
      setCurrentPageOptions={(currentPage) => {
        return {
          to: '.',
          search: {
            ...search,
            snippetsPage: currentPage,
          },
        };
      }}
      setPageSizeOptions={(size) => {
        return {
          to: '.',
          search: {
            ...search,
            snippetsPage: 1,
            snippetsPageSize: size,
          },
        };
      }}
      setSortingOptions={(sortBy) => {
        return {
          to: '.',
          search: {
            ...search,
            snippetsSortBy: updateColumnSorting(search.snippetsSortBy, sortBy),
          },
        };
      }}
    />
  );
};
