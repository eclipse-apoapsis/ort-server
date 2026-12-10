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
import {
  useMutation,
  useQuery,
  useQueryClient,
  useSuspenseQuery,
} from '@tanstack/react-query';
import { Link } from '@tanstack/react-router';
import { GitCompare, Repeat, Timer } from 'lucide-react';
import { useState } from 'react';

import { Organization, OrtRunSummary, Product, Repository } from '@/api';
import {
  deleteRepositoryRunMutation,
  getOrganizationOptions,
  getProductOptions,
  getRepositoryOptions,
  getRepositoryRunOptions,
  getRepositoryRunsOptions,
} from '@/api/@tanstack/react-query.gen';
import { ActionTooltipTrigger } from '@/components/action-tooltip-trigger';
import { RedirectToLastPage } from '@/components/data-table/data-table';
import { DataTablePagination } from '@/components/data-table/data-table-pagination';
import { DeleteDialog } from '@/components/delete-dialog';
import { DeleteIconButton } from '@/components/delete-icon-button';
import { FavoriteButton } from '@/components/favorite-button';
import { LoadingIndicator } from '@/components/loading-indicator';
import { OrtRunJobStatus } from '@/components/ort-run-job-status';
import { RunDuration } from '@/components/run-duration';
import { Sha1Component } from '@/components/sha1-component';
import { StatusMark } from '@/components/status-mark';
import { TimestampWithUTC } from '@/components/timestamp-with-utc';
import {
  Accordion,
  AccordionContent,
  AccordionItem,
  AccordionTrigger,
} from '@/components/ui/accordion';
import { Badge } from '@/components/ui/badge';
import { Button } from '@/components/ui/button';
import { Toggle } from '@/components/ui/toggle';
import {
  Tooltip,
  TooltipContent,
  TooltipTrigger,
} from '@/components/ui/tooltip';
import { config } from '@/config';
import { diffResolvedJobConfigs } from '@/helpers/config-diff';
import { useRepositoryPermission } from '@/hooks/use-authorization';
import { ApiError } from '@/lib/api-error';
import { runDeleted } from '@/lib/entity-cache';
import { toast, toastError } from '@/lib/toast';
import { cn } from '@/lib/utils';
import { buildRunFavorite } from '@/providers/home-data';
import { useTablePrefsStore } from '@/store/table-prefs.store';
import {
  emptyRunComparisonSelection,
  getPreviousRun,
  resetRunComparisonSelection,
  selectRunForComparison,
  type RunComparisonSelection,
} from './repository-runs-table-utils';
import { RunConfigurationDiffDialog } from './run-configuration-diff-dialog';
import { RunItemCounts } from './run-item-counts';

type RepositoryTableProps = {
  orgId: string;
  productId: string;
  repoId: string;
  pageIndex: number;
  pageSize: number;
  search: {
    page?: number | undefined;
    pageSize?: number | undefined;
  };
};

type RunComparisonContext = {
  selection: RunComparisonSelection;
  onSelectRun: (summary: OrtRunSummary) => void;
};

type FavoriteContext = {
  organization?: Organization;
  product?: Product;
  repository?: Repository;
};

const pollInterval = config.pollInterval;

/**
 * The layout of a run, after the width of the list rather than of the window, as the rail takes
 * part of the window. Phones stack the properties of a run; from 42.5rem, a run takes two lines;
 * from 75.5rem, it takes one line under a header that names the columns. The header uses the same
 * grid, so that its names stand over their values; for that, the actions column has a fixed
 * width that fits the two action buttons.
 */
const runGrid = cn(
  'grid items-center gap-x-4 gap-y-2',
  "grid-cols-[auto_minmax(0,1fr)_auto] [grid-template-areas:'run_run_actions'_'status_jobs_jobs'_'findings_findings_findings'_'revision_revision_revision'_'created_created_created']",
  "@[42.5rem]:grid-cols-[6rem_9.5rem_6rem_minmax(0,1fr)_4.375rem] @[42.5rem]:[grid-template-areas:'run_status_jobs_findings_actions'_'revision_revision_revision_created_created']",
  "@[75.5rem]:grid-cols-[6rem_9.5rem_6rem_11rem_minmax(14rem,1fr)_10rem_6rem_4.375rem] @[75.5rem]:[grid-template-areas:'run_status_jobs_findings_revision_created_duration_actions']"
);

const RunComparisonToggle = ({
  summary,
  comparison,
}: {
  summary: OrtRunSummary;
  comparison: RunComparisonContext;
}) => {
  const isSelectedForComparison =
    comparison.selection.baseRun?.index === summary.index ||
    comparison.selection.comparedRun?.index === summary.index;

  const comparisonTooltip = isSelectedForComparison
    ? 'Selected for comparison'
    : comparison.selection.baseRun
      ? 'Select the run to compare against the base run'
      : 'Select the base run for comparison';

  return (
    <Tooltip>
      <TooltipTrigger asChild>
        <Toggle
          aria-label={comparisonTooltip}
          className={isSelectedForComparison ? 'border-brand' : undefined}
          pressed={isSelectedForComparison}
          variant='outline'
          size='xs'
          onPressedChange={() => comparison.onSelectRun(summary)}
        >
          <GitCompare className='size-3.5' />
        </Toggle>
      </TooltipTrigger>
      <TooltipContent>{comparisonTooltip}</TooltipContent>
    </Tooltip>
  );
};

/** The run's number, which opens the run, and its favorite star. */
const RunName = ({
  favoriteContext,
  summary,
}: {
  favoriteContext: FavoriteContext;
  summary: OrtRunSummary;
}) => {
  const { organization, product, repository } = favoriteContext;

  return (
    <div className='flex items-center gap-1 [grid-area:run]'>
      <Link
        className='link font-medium whitespace-nowrap tabular-nums'
        to='/organizations/$orgId/products/$productId/repositories/$repoId/runs/$runIndex'
        params={{
          orgId: summary.organizationId.toString(),
          productId: summary.productId.toString(),
          repoId: summary.repositoryId.toString(),
          runIndex: summary.index.toString(),
        }}
      >
        Run {summary.index}
      </Link>
      {organization && product && repository && (
        <FavoriteButton
          favorite={buildRunFavorite(
            organization,
            product,
            repository,
            summary
          )}
          size='xs'
          variant='ghost'
          className='size-6 p-0'
        />
      )}
    </div>
  );
};

/** The revision of a run, with its configuration context and labels folded below. */
const RevisionCell = ({
  summary,
  comparison,
}: {
  summary: OrtRunSummary;
  comparison: RunComparisonContext;
}) => {
  const hasLabels = Object.keys(summary.labels).length > 0;
  const hasContext = Boolean(
    summary.jobConfigContext || summary.resolvedJobConfigContext
  );
  const toggle = (
    <RunComparisonToggle summary={summary} comparison={comparison} />
  );

  return (
    <div className='flex min-w-0 flex-col gap-1 [grid-area:revision]'>
      <div className='flex min-w-0 items-baseline gap-1.5'>
        <span className='truncate font-medium' title={summary.revision}>
          {summary.revision}
        </span>
        {summary.resolvedRevision &&
          summary.revision !== summary.resolvedRevision && (
            <Sha1Component sha1={summary.resolvedRevision} />
          )}
      </div>
      {hasContext || hasLabels ? (
        <Accordion type='multiple' className='w-full'>
          <AccordionItem value='configuration' className='border-b-0'>
            <AccordionTrigger
              className='text-muted-foreground hover:text-foreground flex-none items-center gap-1 py-0 text-xs font-normal hover:no-underline [&>svg]:size-3.5 [&>svg]:translate-y-0'
              headerClassName='items-center gap-2'
              beforeTrigger={toggle}
            >
              Configuration
            </AccordionTrigger>
            <AccordionContent className='flex flex-col gap-1.5 pt-2 pb-0'>
              {hasContext && (
                <div className='flex flex-wrap items-baseline gap-1.5 text-xs'>
                  <span className='text-muted-foreground'>Context</span>
                  {summary.jobConfigContext && (
                    <span className='break-all'>
                      {summary.jobConfigContext}
                    </span>
                  )}
                  {summary.resolvedJobConfigContext &&
                    summary.jobConfigContext !==
                      summary.resolvedJobConfigContext && (
                      <Sha1Component sha1={summary.resolvedJobConfigContext} />
                    )}
                </div>
              )}
              {hasLabels && (
                <div className='flex w-full flex-wrap gap-1'>
                  {Object.entries(summary.labels).map(([key, value]) => (
                    // Labels can be long sentences, so the badge grows with its wrapped text.
                    <Badge
                      key={key}
                      variant='secondary'
                      className='h-auto min-h-5 max-w-full min-w-0 shrink justify-start py-0.5 font-mono font-normal break-words whitespace-normal'
                    >
                      {key}: {value}
                    </Badge>
                  ))}
                </div>
              )}
            </AccordionContent>
          </AccordionItem>
        </Accordion>
      ) : (
        <div className='flex'>{toggle}</div>
      )}
    </div>
  );
};

/** When a run was created, and by whom. */
const CreatedCell = ({ summary }: { summary: OrtRunSummary }) => (
  <div className='text-muted-foreground flex min-w-0 flex-wrap items-baseline gap-x-1 text-xs tabular-nums @[75.5rem]:flex-col @[75.5rem]:flex-nowrap @[75.5rem]:items-stretch @[75.5rem]:[grid-area:created]'>
    <TimestampWithUTC
      timestamp={summary.createdAt}
      className='w-fit text-left whitespace-nowrap'
    />
    {summary.userDisplayName && (
      <div className='flex min-w-0 items-baseline gap-1'>
        <span className='shrink-0'>by</span>
        {summary.userDisplayName.username ? (
          <Tooltip>
            <TooltipTrigger className='text-foreground min-w-0 truncate text-left'>
              {summary.userDisplayName.fullName ||
                summary.userDisplayName.username}
            </TooltipTrigger>
            <TooltipContent>{summary.userDisplayName.username}</TooltipContent>
          </Tooltip>
        ) : (
          <span className='text-foreground min-w-0 truncate'>
            {summary.userDisplayName.fullName}
          </span>
        )}
      </div>
    )}
  </div>
);

/** Rerun and delete a run. */
const RunActions = ({ summary }: { summary: OrtRunSummary }) => {
  const queryClient = useQueryClient();

  const repository = useSuspenseQuery({
    ...getRepositoryOptions({
      path: {
        repositoryId: summary.repositoryId,
      },
    }),
  });

  const { isAllowed: canTriggerRun } = useRepositoryPermission(
    summary.repositoryId,
    'TRIGGER_ORT_RUN'
  );

  const { isAllowed: canDeleteRun } = useRepositoryPermission(
    summary.repositoryId,
    'DELETE'
  );

  const { mutateAsync: deleteRun } = useMutation({
    ...deleteRepositoryRunMutation(),
    onSuccess() {
      toast.info('Delete Run', {
        description: `Run "${summary.index}" deleted successfully.`,
      });
      runDeleted(queryClient, summary.repositoryId, summary.index);
    },
    onError(error: ApiError) {
      toastError(error.message, error);
    },
  });

  async function handleDelete() {
    await deleteRun({
      path: {
        ortRunIndex: summary.index,
        repositoryId: summary.repositoryId,
      },
    });
  }

  return (
    <div className='flex items-center justify-end gap-1 [grid-area:actions]'>
      <Tooltip>
        <ActionTooltipTrigger disabled={canTriggerRun === false}>
          <Button
            variant='outline'
            asChild
            size='icon'
            disabled={canTriggerRun === false}
          >
            <Link
              to='/organizations/$orgId/products/$productId/repositories/$repoId/create-run'
              params={{
                orgId: summary.organizationId.toString(),
                productId: summary.productId.toString(),
                repoId: summary.repositoryId.toString(),
              }}
              search={{
                rerunIndex: summary.index,
              }}
            >
              <Repeat />
            </Link>
          </Button>
        </ActionTooltipTrigger>
        <TooltipContent>
          {canTriggerRun !== false
            ? 'Create a new run based on this run'
            : 'Insufficient permissions.'}
        </TooltipContent>
      </Tooltip>
      <DeleteDialog
        thingName={
          <>
            run with index <span className='font-bold'>{summary.index}</span>
            from repository{' '}
            <span className='font-bold'>{repository.data.url}</span>
          </>
        }
        uiComponent={<DeleteIconButton />}
        onDelete={handleDelete}
        disabled={canDeleteRun === false}
      />
    </div>
  );
};

const RunRow = ({
  summary,
  previous,
  favoriteContext,
  comparison,
}: {
  summary: OrtRunSummary;
  /** The run before this one, to show how its findings changed since then. */
  previous?: OrtRunSummary;
  favoriteContext: FavoriteContext;
  comparison: RunComparisonContext;
}) => (
  <li
    className={cn(
      runGrid,
      'hover:bg-muted/70 border-b px-3 py-3 text-sm transition-colors last:border-b-0 @[75.5rem]:py-2.5'
    )}
  >
    <RunName favoriteContext={favoriteContext} summary={summary} />
    <div className='[grid-area:status]'>
      <StatusMark status={summary.status} />
    </div>
    <div className='[grid-area:jobs]'>
      <OrtRunJobStatus
        jobs={summary.jobs}
        orgId={summary.organizationId.toString()}
        productId={summary.productId.toString()}
        repoId={summary.repositoryId.toString()}
        runIndex={summary.index.toString()}
      />
    </div>
    <div className='min-w-0 justify-self-start [grid-area:findings]'>
      <RunItemCounts summary={summary} previous={previous} />
    </div>
    <RevisionCell summary={summary} comparison={comparison} />
    {/* One line below the wide layout; there, the two take columns of their own. */}
    <div className='flex min-w-0 flex-wrap items-baseline gap-x-3 gap-y-0.5 [grid-area:created] @[75.5rem]:contents'>
      <CreatedCell summary={summary} />
      <div className='text-muted-foreground flex items-baseline gap-1 text-xs whitespace-nowrap tabular-nums @[75.5rem]:[grid-area:duration]'>
        {/* Without the column header, the icon says what the time is. Centred rather than on the
            baseline, it leaves the baseline of the time to the text, which lines up with the
            creation time beside it. */}
        <Timer aria-hidden className='size-3.5 self-center @[75.5rem]:hidden' />
        <span className='sr-only'>Duration</span>
        <RunDuration
          createdAt={summary.createdAt}
          finishedAt={summary.finishedAt ?? undefined}
        />
      </div>
    </div>
    <RunActions summary={summary} />
  </li>
);

/** The names of the columns, shown when each run takes one line. */
const RunListHeader = () => (
  <div
    aria-hidden
    className={cn(
      runGrid,
      'label-caps text-muted-foreground hidden h-8 border-b px-3 @[75.5rem]:grid'
    )}
  >
    <span className='[grid-area:run]'>Run</span>
    <span className='[grid-area:status]'>Status</span>
    <span className='[grid-area:jobs]'>Jobs</span>
    <span className='[grid-area:findings]'>Findings</span>
    <span className='[grid-area:revision]'>Revision</span>
    <span className='[grid-area:created]'>Created</span>
    <span className='[grid-area:duration]'>Duration</span>
  </div>
);

export const RepositoryRunsTable = ({
  orgId,
  productId,
  repoId,
  pageIndex,
  pageSize,
  search,
}: RepositoryTableProps) => {
  const setRunPageSize = useTablePrefsStore((state) => state.setRunPageSize);
  const repositoryId = Number.parseInt(repoId);
  const [comparisonSelection, setComparisonSelection] = useState(
    emptyRunComparisonSelection
  );

  const handleSelectRunForComparison = (summary: OrtRunSummary) => {
    setComparisonSelection((selection) =>
      selectRunForComparison(selection, summary)
    );
  };

  const handleComparisonDialogOpenChange = (open: boolean) => {
    if (!open) {
      setComparisonSelection(resetRunComparisonSelection());
    }
  };

  const { data: organization } = useQuery({
    ...getOrganizationOptions({
      path: { organizationId: Number.parseInt(orgId) },
    }),
  });

  const { data: product } = useQuery({
    ...getProductOptions({
      path: { productId: Number.parseInt(productId) },
    }),
  });

  const { data: repository } = useQuery({
    ...getRepositoryOptions({
      path: { repositoryId },
    }),
  });

  const selectedBaseRunIndex = comparisonSelection.baseRun?.index;
  const selectedComparedRunIndex = comparisonSelection.comparedRun?.index;
  const hasSelectedRunPair =
    selectedBaseRunIndex !== undefined &&
    selectedComparedRunIndex !== undefined;

  const baseRunQuery = useQuery({
    ...getRepositoryRunOptions({
      path: {
        repositoryId,
        ortRunIndex: selectedBaseRunIndex ?? 0,
      },
    }),
    enabled: hasSelectedRunPair,
  });

  const comparedRunQuery = useQuery({
    ...getRepositoryRunOptions({
      path: {
        repositoryId,
        ortRunIndex: selectedComparedRunIndex ?? 0,
      },
    }),
    enabled: hasSelectedRunPair,
  });

  const {
    data: runs,
    error: runsError,
    isPending: runsIsPending,
    isError: runsIsError,
  } = useQuery({
    ...getRepositoryRunsOptions({
      path: {
        repositoryId,
      },
      // One run more than the page shows, so that the last run of the page can show how it
      // changed since the run before it.
      query: {
        limit: pageSize + 1,
        offset: pageIndex * pageSize,
        sort: '-index',
      },
    }),
    refetchInterval: pollInterval,
  });

  const baseConfig = baseRunQuery.data?.resolvedJobConfigs;
  const comparedConfig = comparedRunQuery.data?.resolvedJobConfigs;
  const comparisonDiff =
    baseConfig && comparedConfig
      ? diffResolvedJobConfigs(baseConfig, comparedConfig)
      : undefined;

  if (runsIsPending) {
    return <LoadingIndicator />;
  }

  if (runsIsError) {
    toastError('Unable to load data', runsError);
    return;
  }

  const selectedBaseRun = comparisonSelection.baseRun;
  const selectedComparedRun = comparisonSelection.comparedRun;
  const canRenderComparisonDialog =
    selectedBaseRun !== undefined && selectedComparedRun !== undefined;

  const isComparisonConfigurationMissing = Boolean(
    baseRunQuery.data &&
    comparedRunQuery.data &&
    (!baseRunQuery.data.resolvedJobConfigs ||
      !comparedRunQuery.data.resolvedJobConfigs)
  );

  const favoriteContext = { organization, product, repository };
  const comparison = {
    selection: comparisonSelection,
    onSelectRun: handleSelectRunForComparison,
  };
  const pageRuns = runs.data.slice(0, pageSize);
  const totalPages = Math.ceil(runs.pagination.totalCount / pageSize);
  const setCurrentPageOptions = (currentPage: number) => ({
    search: { ...search, page: currentPage },
  });

  return (
    <div className='flex flex-col gap-2.5'>
      {pageRuns.length === 0 ? (
        <>
          <p className='text-muted-foreground py-6 text-center text-sm'>
            No runs yet.
          </p>
          <RedirectToLastPage
            currentPage={pageIndex + 1}
            totalPages={totalPages}
            setCurrentPageOptions={setCurrentPageOptions}
          />
        </>
      ) : (
        <>
          <div className='@container'>
            <RunListHeader />
            <ol aria-label='Runs'>
              {pageRuns.map((summary) => (
                <RunRow
                  key={summary.id}
                  summary={summary}
                  previous={getPreviousRun(runs.data, summary.index)}
                  favoriteContext={favoriteContext}
                  comparison={comparison}
                />
              ))}
            </ol>
          </div>
          <DataTablePagination
            currentPage={pageIndex + 1}
            pageSize={pageSize}
            totalPages={totalPages}
            setCurrentPageOptions={setCurrentPageOptions}
            setPageSizeOptions={(size) => {
              setRunPageSize(size);
              return {
                search: { ...search, page: 1, pageSize: size },
              };
            }}
          />
        </>
      )}
      {canRenderComparisonDialog && (
        <RunConfigurationDiffDialog
          open={comparisonSelection.isDialogOpen}
          onOpenChange={handleComparisonDialogOpenChange}
          baseRunIndex={selectedBaseRun.index}
          comparedRunIndex={selectedComparedRun.index}
          diff={comparisonDiff}
          isLoading={baseRunQuery.isPending || comparedRunQuery.isPending}
          isError={baseRunQuery.isError || comparedRunQuery.isError}
          isConfigurationMissing={isComparisonConfigurationMissing}
        />
      )}
    </div>
  );
};
