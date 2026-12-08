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
import { Link } from '@tanstack/react-router';
import { ArrowRight } from 'lucide-react';
import type { ReactNode } from 'react';

import type { Identifier, OrtRun } from '@/api';
import { getRunRuleViolationsOptions } from '@/api/@tanstack/react-query.gen';
import { SheetSection } from '@/components/page-header';
import { Skeleton } from '@/components/ui/skeleton';
import {
  getRuleViolationSeverityBackgroundColor,
  getVulnerabilityRatingBackgroundColor,
} from '@/helpers/get-status-class';
import {
  getPackageIdString,
  identifierToString,
} from '@/helpers/identifier-conversion';
import { isJobFinished } from '@/helpers/job-helpers';
import {
  findHighestEpssScore,
  formatEpssValue,
} from '@/helpers/vulnerability-statistics';
import { cn } from '@/lib/utils';
import type { PackageIdType } from '@/schemas';
import { useUserSettingsStore } from '@/store/user-settings.store';
import { getPreparedRunVulnerabilitiesOptions } from './prepared-run-vulnerabilities';

type PreviewProps = {
  ortRun: OrtRun;
  params: {
    orgId: string;
    productId: string;
    repoId: string;
    runIndex: string;
  };
};

/** How many findings each preview lists. */
const PREVIEW_ROWS = 6;

/** The sorting the rule violations page opens with: most severe first. */
const RULE_VIOLATION_SORTING = [{ id: 'severity', desc: true }];

/** The sorting the vulnerabilities page opens with: highest rating, then most likely exploited. */
const VULNERABILITY_SORTING = [
  { id: 'rating', desc: true },
  { id: 'epssScore', desc: true },
];

const PreviewEmpty = ({ children }: { children: ReactNode }) => (
  <p className='text-muted-foreground border-t py-6 text-sm'>{children}</p>
);

const SeverityMark = ({
  label,
  colorClass,
}: {
  label: string;
  colorClass: string;
}) => (
  <span className='text-2xs tracking-caps flex items-center gap-1.5 font-semibold uppercase'>
    <span aria-hidden className={cn('size-2 shrink-0', colorClass)} />
    {label}
  </span>
);

const ViewAll = ({ children }: { children: ReactNode }) => (
  <span className='text-muted-foreground hover:text-foreground flex items-center gap-1 text-sm transition-colors'>
    {children}
    <ArrowRight className='size-3.5' />
  </span>
);

const PreviewSkeleton = () =>
  Array.from({ length: 4 }).map((_, i) => (
    <li key={i} className='py-2.5'>
      <Skeleton className='h-8 w-full' />
    </li>
  ));

/**
 * The package or project of a finding, as its page filters by it. Projects have no PURL, so they
 * fall back to their identifier, which the PURL filter matches too.
 */
const getSubject = (
  identifier: Identifier | null | undefined,
  purl: string | null | undefined,
  packageIdType: PackageIdType
) =>
  getPackageIdString({ packageId: identifier, purl }, packageIdType) ||
  identifierToString(identifier) ||
  undefined;

// A preview row links to its finding: its page filtered to it, with its row opened.
const previewRowClassName =
  'hover:bg-muted/60 focus-visible:bg-muted/60 -mx-1 grid gap-x-3 px-1 py-2 text-sm transition-colors';

/** The most severe unresolved rule violations of a run, each linking to its finding. */
export const RuleViolationsPreview = ({ ortRun, params }: PreviewProps) => {
  const packageIdType = useUserSettingsStore((state) => state.packageIdType);
  const status = ortRun.jobs.evaluator?.status;
  const { data, isError } = useQuery({
    ...getRunRuleViolationsOptions({
      path: { runId: ortRun.id },
      query: { limit: PREVIEW_ROWS, sort: '-severity', resolved: false },
    }),
    enabled: isJobFinished(status) === true,
  });

  return (
    <SheetSection
      title='Rule violations'
      meta={data ? `${data.pagination.totalCount} unresolved` : undefined}
      actions={
        <Link
          to='/organizations/$orgId/products/$productId/repositories/$repoId/runs/$runIndex/rule-violations'
          params={params}
          search={{
            sortBy: RULE_VIOLATION_SORTING,
            itemResolved: ['Unresolved'],
          }}
        >
          <ViewAll>All rule violations</ViewAll>
        </Link>
      }
    >
      {(ortRun.resolvedJobConfigs ?? ortRun.jobConfigs).evaluator == null ? (
        <PreviewEmpty>The evaluator was not part of this run.</PreviewEmpty>
      ) : !isJobFinished(status) ? (
        <PreviewEmpty>
          {ortRun.status === 'FAILED'
            ? 'The run failed before the evaluator finished.'
            : 'Waiting for the evaluator.'}
        </PreviewEmpty>
      ) : isError ? (
        <PreviewEmpty>The rule violations could not be loaded.</PreviewEmpty>
      ) : data && data.data.length === 0 ? (
        // A failed job may not have stored any results, so an empty list is no clean result.
        status === 'FAILED' ? (
          <PreviewEmpty>The evaluator failed.</PreviewEmpty>
        ) : (
          <PreviewEmpty>No unresolved rule violations.</PreviewEmpty>
        )
      ) : (
        <ul className='divide-y border-t'>
          {data?.data.map((violation, index) => {
            const subject = getSubject(
              violation.id,
              violation.purl,
              packageIdType
            );

            return (
              <li key={index}>
                <Link
                  to='/organizations/$orgId/products/$productId/repositories/$repoId/runs/$runIndex/rule-violations'
                  params={params}
                  search={{
                    rule: [violation.rule],
                    pkgId: subject,
                    itemResolved: ['Unresolved'],
                    sortBy: RULE_VIOLATION_SORTING,
                    marked: '0',
                  }}
                  aria-label={`${violation.severity} rule violation ${violation.rule}${subject ? ` in ${subject}` : ''}`}
                  className={cn(
                    previewRowClassName,
                    'grid-cols-[5.5rem_minmax(0,1fr)]'
                  )}
                >
                  <SeverityMark
                    label={violation.severity}
                    colorClass={getRuleViolationSeverityBackgroundColor(
                      violation.severity
                    )}
                  />
                  <div className='min-w-0'>
                    <div className='truncate font-mono text-xs font-medium'>
                      {violation.rule}
                    </div>
                    <div
                      className={cn(
                        'text-muted-foreground truncate text-xs',
                        subject && 'font-mono'
                      )}
                    >
                      {subject ?? violation.license ?? violation.message}
                    </div>
                  </div>
                </Link>
              </li>
            );
          }) ?? <PreviewSkeleton />}
        </ul>
      )}
    </SheetSection>
  );
};

/** The most severe unresolved vulnerabilities of a run, each linking to its finding. */
export const VulnerabilitiesPreview = ({ ortRun, params }: PreviewProps) => {
  const packageIdType = useUserSettingsStore((state) => state.packageIdType);
  const status = ortRun.jobs.advisor?.status;
  const { data, isError } = useQuery({
    ...getPreparedRunVulnerabilitiesOptions({
      path: { runId: ortRun.id },
      query: {
        limit: PREVIEW_ROWS,
        sort: '-rating,-epssScore',
        resolved: false,
      },
    }),
    enabled: isJobFinished(status) === true,
  });

  return (
    <SheetSection
      title='Vulnerabilities'
      meta={data ? `${data.pagination.totalCount} unresolved` : undefined}
      actions={
        <Link
          to='/organizations/$orgId/products/$productId/repositories/$repoId/runs/$runIndex/vulnerabilities'
          params={params}
          search={{
            sortBy: VULNERABILITY_SORTING,
            itemResolved: ['Unresolved'],
          }}
        >
          <ViewAll>All vulnerabilities</ViewAll>
        </Link>
      }
    >
      {(ortRun.resolvedJobConfigs ?? ortRun.jobConfigs).advisor == null ? (
        <PreviewEmpty>The advisor was not part of this run.</PreviewEmpty>
      ) : !isJobFinished(status) ? (
        <PreviewEmpty>
          {ortRun.status === 'FAILED'
            ? 'The run failed before the advisor finished.'
            : 'Waiting for the advisor.'}
        </PreviewEmpty>
      ) : isError ? (
        <PreviewEmpty>The vulnerabilities could not be loaded.</PreviewEmpty>
      ) : data && data.data.length === 0 ? (
        // A failed job may not have stored any results, so an empty list is no clean result.
        status === 'FAILED' ? (
          <PreviewEmpty>The advisor failed.</PreviewEmpty>
        ) : (
          <PreviewEmpty>No unresolved vulnerabilities.</PreviewEmpty>
        )
      ) : (
        <ul className='divide-y border-t'>
          {data?.data.map((item, index) => {
            const epssScore = findHighestEpssScore(item.vulnerability)?.score;
            const pkgId = getSubject(item.identifier, item.purl, packageIdType);

            return (
              <li key={index}>
                <Link
                  to='/organizations/$orgId/products/$productId/repositories/$repoId/runs/$runIndex/vulnerabilities'
                  params={params}
                  search={{
                    externalId: item.vulnerability.externalId,
                    pkgId,
                    itemResolved: ['Unresolved'],
                    sortBy: VULNERABILITY_SORTING,
                    marked: '0',
                  }}
                  aria-label={`${item.rating} vulnerability ${item.vulnerability.externalId}${pkgId ? ` in ${pkgId}` : ''}`}
                  className={cn(
                    previewRowClassName,
                    'grid-cols-[5.5rem_minmax(0,1fr)_auto]'
                  )}
                >
                  <SeverityMark
                    label={item.rating}
                    colorClass={getVulnerabilityRatingBackgroundColor(
                      item.rating
                    )}
                  />
                  <div className='min-w-0'>
                    <div className='truncate font-mono text-xs font-medium'>
                      {item.vulnerability.externalId}
                    </div>
                    <div className='text-muted-foreground truncate font-mono text-xs'>
                      {pkgId}
                    </div>
                  </div>
                  <div className='text-muted-foreground text-right text-xs'>
                    {epssScore !== undefined && (
                      <>
                        <span className='text-foreground font-medium'>
                          {formatEpssValue(epssScore)}
                        </span>{' '}
                        EPSS
                      </>
                    )}
                  </div>
                </Link>
              </li>
            );
          }) ?? <PreviewSkeleton />}
        </ul>
      )}
    </SheetSection>
  );
};
