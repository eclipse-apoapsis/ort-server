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
import { getRouteApi, Link } from '@tanstack/react-router';

import { Identifier, LicenseFindingStatus, ResolvedLicenses } from '@/api';
import { HelpButton } from '@/components/help/help-button';
import { LoadingIndicator } from '@/components/loading-indicator';
import {
  Accordion,
  AccordionContent,
  AccordionItem,
  AccordionTrigger,
} from '@/components/ui/accordion';
import type { HelpTopic } from '@/help/topics';
import { identifierToString } from '@/helpers/identifier-conversion';
import { isEffectiveLicenseUndetermined } from '@/helpers/licenses/resolved-licenses';
import { getDetectedExpressionsOptions } from './detected-expressions';
import { AppliedLicenseChoices } from './resolved-licenses';
import { SpdxExpressionBadgeGroup } from './spdx-expression-badge-group';

const ALL_STATUSES: LicenseFindingStatus[] = [
  'INCLUDED',
  'CURATED',
  'EXCLUDED',
  'REMOVED',
];

const routeApi = getRouteApi(
  '/organizations/$orgId/products/$productId/repositories/$repoId/runs/$runIndex'
);

export type LicensesAccordionProps = {
  runId: number;
  identifier: Identifier;
  declaredLicenses: string[];

  /**
   * The licenses that ORT resolved for the package or project. If they are missing, only the declared and detected
   * licenses are shown.
   */
  resolvedLicenses?: ResolvedLicenses | null;

  /** Whether to hide the concluded license, which projects never have. */
  hideConcludedLicense?: boolean;
};

/** A row for a single license expression that ORT resolved, like the concluded or effective license. */
const ResolvedLicenseRow = ({
  label,
  topic,
  license,
  missingText,
}: {
  label: string;
  topic: HelpTopic;
  license: string | null | undefined;
  missingText: string;
}) => (
  <>
    <div className='flex items-center gap-1'>
      <div className='font-semibold'>{label}:</div>
      <HelpButton topic={topic} />
    </div>
    {license ? (
      <div className='flex flex-wrap gap-1'>
        <SpdxExpressionBadgeGroup expression={license} />
      </div>
    ) : (
      <div className='text-muted-foreground italic'>{missingText}</div>
    )}
  </>
);

export const LicensesAccordion = ({
  runId,
  identifier,
  declaredLicenses,
  resolvedLicenses,
  hideConcludedLicense = false,
}: LicensesAccordionProps) => {
  const appliedLicenseChoices = resolvedLicenses?.appliedLicenseChoices ?? [];

  const params = routeApi.useParams();
  const identifierString = identifierToString(identifier);
  const { data: licenses, isPending } = useQuery(
    getDetectedExpressionsOptions(runId, identifierString)
  );

  // All findings of the package or project, also those that ORT does not use: findings that are excluded by a path
  // exclude or removed by a license finding curation do not show up in the detected licenses.
  const allFindingsSearch = {
    tab: 'package' as const,
    pkg: identifierString,
    status: ALL_STATUSES,
    showExcluded: true,
  };

  return (
    <Accordion type='multiple' className='w-full'>
      <AccordionItem value='licenses'>
        <AccordionTrigger className='py-0 font-bold'>Licenses</AccordionTrigger>
        <AccordionContent>
          <div className='grid grid-cols-[auto_minmax(0,1fr)] items-baseline gap-x-2 gap-y-2 pt-2 pl-2 text-sm'>
            {resolvedLicenses && !hideConcludedLicense && (
              <ResolvedLicenseRow
                label='Concluded'
                topic='license-findings#concluded-license'
                license={resolvedLicenses.concludedLicense}
                missingText='No concluded license.'
              />
            )}

            <div className='flex items-center gap-1'>
              <div className='font-semibold'>Declared:</div>
              <HelpButton topic='license-findings#declared-license' />
            </div>
            {declaredLicenses.length ? (
              <div className='flex flex-wrap gap-1'>
                {declaredLicenses.map((license, index) => (
                  <SpdxExpressionBadgeGroup
                    key={`${license}-${index}`}
                    expression={license}
                    suffix={
                      index < declaredLicenses.length - 1 ? ',' : undefined
                    }
                  />
                ))}
              </div>
            ) : (
              <div className='text-muted-foreground italic'>
                No declared licenses.
              </div>
            )}

            <div className='flex items-center gap-1'>
              <div className='font-semibold'>Detected:</div>
              <HelpButton topic='license-findings#detected-license' />
            </div>
            {isPending ? (
              <LoadingIndicator />
            ) : licenses?.length ? (
              <div className='flex flex-wrap gap-1'>
                {licenses.map((license, index) => (
                  <Link
                    key={`${license}-${index}`}
                    className='hover:opacity-80'
                    to='/organizations/$orgId/products/$productId/repositories/$repoId/runs/$runIndex/license-findings'
                    params={params}
                    search={{
                      tab: 'expression',
                      expression: license,
                      pkg: identifierString,
                      showExcluded: true,
                    }}
                  >
                    <SpdxExpressionBadgeGroup
                      expression={license}
                      suffix={index < licenses.length - 1 ? ',' : undefined}
                    />
                  </Link>
                ))}
                <Link
                  className='link'
                  to='/organizations/$orgId/products/$productId/repositories/$repoId/runs/$runIndex/license-findings'
                  params={params}
                  search={allFindingsSearch}
                >
                  Show all findings
                </Link>
              </div>
            ) : (
              <div className='text-muted-foreground italic'>
                No licenses detected.{' '}
                <Link
                  className='link not-italic'
                  to='/organizations/$orgId/products/$productId/repositories/$repoId/runs/$runIndex/license-findings'
                  params={params}
                  search={allFindingsSearch}
                >
                  Show all findings
                </Link>
              </div>
            )}

            {resolvedLicenses && (
              <ResolvedLicenseRow
                label='Effective'
                topic='license-findings#effective-license'
                license={resolvedLicenses.effectiveLicense}
                missingText={
                  isEffectiveLicenseUndetermined(resolvedLicenses)
                    ? 'Not determined.'
                    : 'No effective license.'
                }
              />
            )}

            {appliedLicenseChoices.length > 0 && (
              <>
                <div className='flex items-center gap-1'>
                  <div className='font-semibold'>License Choices:</div>
                  <HelpButton topic='license-findings#license-choices' />
                </div>
                <AppliedLicenseChoices choices={appliedLicenseChoices} />
              </>
            )}
          </div>
        </AccordionContent>
      </AccordionItem>
    </Accordion>
  );
};
