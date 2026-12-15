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

import { ChevronDown, ChevronsUpDown, ChevronUp } from 'lucide-react';
import type { ReactNode } from 'react';

import type {
  CopyrightFindingStatus,
  DetectedCopyrightFinding,
  DetectedLicenseExpressionSummary,
  DetectedLicenseFinding,
  DetectedLicensePackageSummary,
  DetectedLicenseSummary,
  LicenseCategory,
  LicenseFindingStatus,
  PathExclude,
} from '@/api';
import swhLogo from '@/assets/software-heritage-logo.svg';
import { CopyToClipboard } from '@/components/copy-to-clipboard';
import { Badge } from '@/components/ui/badge';
import { Button } from '@/components/ui/button';
import {
  Table,
  TableBody,
  TableCell,
  TableHead,
  TableHeader,
  TableRow,
} from '@/components/ui/table';
import {
  Tooltip,
  TooltipContent,
  TooltipTrigger,
} from '@/components/ui/tooltip';
import { identifierToString } from '@/helpers/identifier-conversion';
import { createLicenseFindingCurationTemplate } from '@/lib/license-finding-curation';
import { buildSwhBrowseUrl } from '@/lib/software-heritage';
import { cn, formatLineRange } from '@/lib/utils';
import type { PackageIdType } from '@/schemas';
import {
  copyrightFindingStatusLabels,
  getDisplayId,
  licenseFindingStatusLabels,
  tokenizeExpression,
} from './detected-licenses-state';

const licenseFindingStatusClasses: Record<LicenseFindingStatus, string> = {
  INCLUDED: 'border-transparent bg-ok-soft text-ok',
  CURATED: 'border-transparent bg-accent text-accent-foreground',
  EXCLUDED: 'border-transparent bg-neutral-soft text-muted-foreground',
  REMOVED: 'border-transparent bg-err-soft text-err',
};

const copyrightFindingStatusClasses: Record<CopyrightFindingStatus, string> = {
  MATCHED: 'border-transparent bg-ok-soft text-ok',
  UNMATCHED: 'border-transparent bg-warn-soft text-warn',
  GARBAGE: 'border-transparent bg-err-soft text-err',
  EXCLUDED: 'border-transparent bg-neutral-soft text-muted-foreground',
};

const WithTooltip = ({
  content,
  children,
}: {
  content?: ReactNode;
  children: ReactNode;
}) =>
  content ? (
    <Tooltip>
      <TooltipTrigger asChild>
        {/* The trigger can be focused, so that the explanation is also available with the keyboard. */}
        <span
          tabIndex={0}
          className='focus-visible:ring-ring cursor-help rounded-sm focus-visible:ring-2 focus-visible:outline-none'
        >
          {children}
        </span>
      </TooltipTrigger>
      <TooltipContent className='max-w-sm'>{content}</TooltipContent>
    </Tooltip>
  ) : (
    <>{children}</>
  );

const describePathExcludes = (pathExcludes: PathExclude[]) =>
  pathExcludes.length === 0
    ? undefined
    : pathExcludes
        .map(
          (exclude) =>
            `Path exclude ${exclude.pattern} (${exclude.reason})` +
            (exclude.comment ? `: ${exclude.comment}` : '')
        )
        .join('; ');

/** Explain why a license finding has its status, with the curation or the path excludes that were applied. */
const describeLicenseFindingStatus = (finding: DetectedLicenseFinding) => {
  const curation = finding.curation
    ? `License finding curation (${finding.curation.reason})` +
      (finding.curation.comment ? `: ${finding.curation.comment}` : '')
    : undefined;

  switch (finding.status) {
    case 'EXCLUDED':
      return describePathExcludes(finding.pathExcludes);
    case 'CURATED':
    case 'REMOVED':
      return curation;
    default:
      return undefined;
  }
};

const describeCopyrightFindingStatus = (finding: DetectedCopyrightFinding) => {
  switch (finding.status) {
    case 'EXCLUDED':
      return describePathExcludes(finding.pathExcludes);
    case 'GARBAGE':
      return 'The statement is configured as copyright garbage.';
    case 'UNMATCHED':
      return 'No license finding is close enough to this statement to assign it to a license.';
    default:
      return undefined;
  }
};

/**
 * Render a license expression. Licenses that a license choice removed from the effective license are struck through.
 */
export const LicenseExpression = ({
  expression,
  notChosenLicenses,
}: {
  expression: string;
  notChosenLicenses?: string[];
}) => {
  if (expression === 'NONE') {
    return <span className='text-muted-foreground'>NONE</span>;
  }

  return (
    <span className='font-mono text-xs'>
      {tokenizeExpression(expression, notChosenLicenses).map((token, index) =>
        token.kind === 'operator' ? (
          <span key={index} className='text-muted-foreground'>
            {token.text === 'AND' || token.text === 'OR'
              ? ` ${token.text} `
              : token.text}
          </span>
        ) : token.notChosen ? (
          <WithTooltip
            key={index}
            content='Not chosen: a license choice selects another license of this expression. ORT rules do not see this license, and it is not part of the effective license.'
          >
            <span className='text-muted-foreground line-through'>
              {token.text}
            </span>
          </WithTooltip>
        ) : (
          <span key={index}>{token.text}</span>
        )
      )}
    </span>
  );
};

/** Render the categories of a license, or a hint if they are unknown, as the license classifications were not read. */
const CategoryBadges = ({
  categories,
  descriptions,
}: {
  categories: string[];
  descriptions?: Map<string, string | null | undefined>;
}) => {
  if (!descriptions) {
    return (
      <WithTooltip content='The license classifications are read by the evaluator and the reporter, and neither has finished.'>
        <span className='text-muted-foreground'>Unknown</span>
      </WithTooltip>
    );
  }

  if (categories.length === 0) {
    return (
      <WithTooltip content='The license classifications do not assign a category to this license.'>
        <Badge className='bg-warn-soft text-warn border-transparent'>
          Uncategorized
        </Badge>
      </WithTooltip>
    );
  }

  return (
    <div className='flex flex-wrap gap-1'>
      {categories.map((category) => (
        <WithTooltip
          key={category}
          content={descriptions.get(category) || undefined}
        >
          <Badge variant='outline'>{category}</Badge>
        </WithTooltip>
      ))}
    </div>
  );
};

export type Sorting = { id: string; desc: boolean };

type SortProps = {
  sorting: Sorting[];
  onSort: (sorting: Sorting) => void;
};

/** A table head that sorts the table by its column on the server: descending first, as the counts are of interest. */
const SortHead = ({
  id,
  label,
  className,
  sorting,
  onSort,
}: SortProps & { id: string; label: string; className?: string }) => {
  const current = sorting[0]?.id === id ? sorting[0] : undefined;
  const Icon = !current
    ? ChevronsUpDown
    : current.desc
      ? ChevronDown
      : ChevronUp;

  return (
    <TableHead
      className={className}
      aria-sort={
        !current ? undefined : current.desc ? 'descending' : 'ascending'
      }
    >
      <button
        type='button'
        className='label-caps flex items-center gap-1'
        onClick={() => onSort({ id, desc: current ? !current.desc : true })}
      >
        {label}
        <Icon className='size-3.5' />
      </button>
    </TableHead>
  );
};

const EmptyRow = ({ columns }: { columns: number }) => (
  <TableRow>
    <TableCell colSpan={columns} className='text-muted-foreground text-center'>
      Nothing matches the filters.
    </TableCell>
  </TableRow>
);

const ShowCopyrightsButton = ({
  label,
  onClick,
}: {
  label: string;
  onClick: () => void;
}) => (
  <Button
    variant='link'
    size='sm'
    className='h-auto p-0'
    aria-label={label}
    onClick={(event) => {
      event.stopPropagation();
      onClick();
    }}
  >
    Copyrights
  </Button>
);

/** The props of a row that is selected with a click, or with the keyboard. */
const selectableRowProps = (selected: boolean, onSelect: () => void) => ({
  className: cn('cursor-pointer', selected && 'bg-accent hover:bg-accent'),
  'aria-selected': selected,
  tabIndex: 0,
  onClick: onSelect,
  onKeyDown: (event: React.KeyboardEvent) => {
    if (event.target !== event.currentTarget) return;
    if (event.key === 'Enter' || event.key === ' ') {
      event.preventDefault();
      onSelect();
    }
  },
});

export const LicenseTable = ({
  rows,
  categories,
  selected,
  onSelect,
  onShowCopyrights,
  ...sort
}: SortProps & {
  rows: DetectedLicenseSummary[];
  /** The license categories of the run, or undefined if they are not known. */
  categories?: LicenseCategory[];
  selected?: string;
  onSelect: (license: string) => void;
  onShowCopyrights?: (license: string) => void;
}) => {
  const descriptions =
    categories && new Map(categories.map((c) => [c.name, c.description]));

  return (
    <Table>
      <TableHeader>
        <TableRow>
          <SortHead
            id='license'
            label='License'
            className='w-[35%]'
            {...sort}
          />
          <TableHead className='label-caps w-[30%]'>Categories</TableHead>
          <SortHead id='packageCount' label='Packages' {...sort} />
          <SortHead id='findingCount' label='Findings' {...sort} />
          <TableHead />
        </TableRow>
      </TableHeader>
      <TableBody>
        {rows.length === 0 && <EmptyRow columns={5} />}
        {rows.map((row) => (
          <TableRow
            key={row.license}
            {...selectableRowProps(selected === row.license, () =>
              onSelect(row.license)
            )}
          >
            <TableCell className='font-mono text-xs whitespace-normal'>
              {row.license}
            </TableCell>
            <TableCell className='whitespace-normal'>
              <CategoryBadges
                categories={row.categories}
                descriptions={descriptions}
              />
            </TableCell>
            <TableCell>{row.packageCount}</TableCell>
            <TableCell>{row.findingCount}</TableCell>
            <TableCell>
              {onShowCopyrights && (
                <ShowCopyrightsButton
                  label={`Copyrights for ${row.license}`}
                  onClick={() => onShowCopyrights(row.license)}
                />
              )}
            </TableCell>
          </TableRow>
        ))}
      </TableBody>
    </Table>
  );
};

export const ExpressionTable = ({
  rows,
  selected,
  onSelect,
  onShowCopyrights,
  ...sort
}: SortProps & {
  rows: DetectedLicenseExpressionSummary[];
  selected?: string;
  onSelect: (expression: string) => void;
  onShowCopyrights?: (expression: string) => void;
}) => (
  <Table>
    <TableHeader>
      <TableRow>
        <SortHead
          id='expression'
          label='Expression'
          className='w-[65%]'
          {...sort}
        />
        <SortHead id='packageCount' label='Packages' {...sort} />
        <SortHead id='findingCount' label='Findings' {...sort} />
        <TableHead />
      </TableRow>
    </TableHeader>
    <TableBody>
      {rows.length === 0 && <EmptyRow columns={4} />}
      {rows.map((row) => (
        <TableRow
          key={row.expression}
          {...selectableRowProps(selected === row.expression, () =>
            onSelect(row.expression)
          )}
        >
          <TableCell className='whitespace-normal'>
            <LicenseExpression expression={row.expression} />
          </TableCell>
          <TableCell>{row.packageCount}</TableCell>
          <TableCell>{row.findingCount}</TableCell>
          <TableCell>
            {onShowCopyrights && (
              <ShowCopyrightsButton
                label={`Copyrights for ${row.expression}`}
                onClick={() => onShowCopyrights(row.expression)}
              />
            )}
          </TableCell>
        </TableRow>
      ))}
    </TableBody>
  </Table>
);

export const PackageTable = ({
  rows,
  selected,
  onSelect,
  onShowCopyrights,
  packageIdType,
  ...sort
}: SortProps & {
  rows: DetectedLicensePackageSummary[];
  selected?: string;
  onSelect: (pkg: string) => void;
  onShowCopyrights: (pkg: string) => void;
  packageIdType: PackageIdType;
}) => (
  <Table>
    <TableHeader>
      <TableRow>
        <SortHead
          id='identifier'
          label='Package or project'
          className='w-[60%]'
          {...sort}
        />
        <SortHead id='expressionCount' label='Expressions' {...sort} />
        <SortHead id='findingCount' label='Findings' {...sort} />
        <TableHead />
      </TableRow>
    </TableHeader>
    <TableBody>
      {rows.length === 0 && <EmptyRow columns={4} />}
      {rows.map((row) => {
        const id = identifierToString(row.identifier);
        const displayId = getDisplayId(row, packageIdType);

        return (
          <TableRow
            key={id}
            {...selectableRowProps(selected === id, () => onSelect(id))}
          >
            <TableCell className='whitespace-normal'>
              <div className='flex flex-wrap items-center gap-2'>
                <span className='font-medium break-all'>{displayId}</span>
                <Badge variant='outline'>
                  {row.isProject ? 'Project' : 'Package'}
                </Badge>
                {row.excluded && (
                  <WithTooltip content='The package or project is excluded by the configuration of the repository.'>
                    <Badge className={licenseFindingStatusClasses.EXCLUDED}>
                      Excluded
                    </Badge>
                  </WithTooltip>
                )}
              </div>
            </TableCell>
            <TableCell>{row.expressionCount}</TableCell>
            <TableCell>{row.findingCount}</TableCell>
            <TableCell>
              <ShowCopyrightsButton
                label={`Copyrights for ${displayId}`}
                onClick={() => onShowCopyrights(id)}
              />
            </TableCell>
          </TableRow>
        );
      })}
    </TableBody>
  </Table>
);

/**
 * A link that opens the file of a finding at its lines in the Software Heritage archive. The link is created from the
 * package URL, so it is only shown for packages of a type that is supported, not for projects.
 */
const SoftwareHeritageLink = ({
  finding,
}: {
  finding: Pick<
    DetectedLicenseFinding,
    'purl' | 'path' | 'startLine' | 'endLine'
  >;
}) => {
  const url = finding.purl
    ? buildSwhBrowseUrl(
        finding.purl,
        finding.path,
        finding.startLine,
        finding.endLine
      )
    : null;

  if (!url) return null;

  return (
    <Tooltip>
      <TooltipTrigger asChild>
        <a
          href={url}
          target='_blank'
          rel='noopener noreferrer'
          className='mt-0.5 shrink-0'
        >
          <img src={swhLogo} alt='Software Heritage' className='h-4 w-4' />
        </a>
      </TooltipTrigger>
      <TooltipContent>View in Software Heritage</TooltipContent>
    </Tooltip>
  );
};

export const FindingsTable = ({
  findings,
  onSelectPackage,
  packageIdType,
}: {
  findings: DetectedLicenseFinding[];
  onSelectPackage: (pkg: string) => void;
  packageIdType: PackageIdType;
}) => (
  <Table>
    <TableHeader>
      <TableRow>
        <TableHead className='w-[24%]'>Package or project</TableHead>
        <TableHead className='w-[28%]'>Path</TableHead>
        <TableHead>Lines</TableHead>
        <TableHead className='w-[24%]'>Expression</TableHead>
        <TableHead>Status</TableHead>
        <TableHead>Score</TableHead>
        <TableHead className='w-10' />
      </TableRow>
    </TableHeader>
    <TableBody>
      {findings.length === 0 && <EmptyRow columns={7} />}
      {findings.map((finding) => {
        const id = identifierToString(finding.identifier);
        const displayId = getDisplayId(finding, packageIdType);

        return (
          <TableRow
            key={`${id}|${finding.path}|${finding.startLine}|${finding.endLine}|${finding.detectedExpression}`}
          >
            <TableCell className='whitespace-normal'>
              <Button
                variant='link'
                size='sm'
                className='h-auto p-0 text-left break-all whitespace-normal'
                onClick={() => onSelectPackage(id)}
              >
                {displayId}
              </Button>
            </TableCell>
            <TableCell className='font-mono text-xs break-all whitespace-normal'>
              <div className='flex items-start gap-2'>
                <span>{finding.path}</span>
                <SoftwareHeritageLink finding={finding} />
              </div>
            </TableCell>
            <TableCell className='text-muted-foreground'>
              {formatLineRange(finding.startLine, finding.endLine)}
            </TableCell>
            <TableCell className='whitespace-normal'>
              <div className='flex flex-col'>
                <LicenseExpression
                  expression={finding.expression}
                  notChosenLicenses={finding.notChosenLicenses}
                />
                {finding.detectedExpression !== finding.expression && (
                  <span className='text-muted-foreground text-xs'>
                    was {finding.detectedExpression}
                  </span>
                )}
              </div>
            </TableCell>
            <TableCell>
              <WithTooltip content={describeLicenseFindingStatus(finding)}>
                <Badge className={licenseFindingStatusClasses[finding.status]}>
                  {licenseFindingStatusLabels[finding.status]}
                </Badge>
              </WithTooltip>
            </TableCell>
            <TableCell className='text-muted-foreground'>
              {finding.score ?? '-'}
            </TableCell>
            <TableCell>
              <CopyToClipboard
                copyText={createLicenseFindingCurationTemplate({
                  id,
                  path: finding.path,
                  startLine: finding.startLine,
                  endLine: finding.endLine,
                  detectedLicense: finding.detectedExpression,
                })}
                tooltipText='Copy a license finding curation for this finding'
              />
            </TableCell>
          </TableRow>
        );
      })}
    </TableBody>
  </Table>
);

export const CopyrightTable = ({
  findings,
  onSelectPackage,
  packageIdType,
  ...sort
}: SortProps & {
  findings: DetectedCopyrightFinding[];
  onSelectPackage: (pkg: string) => void;
  packageIdType: PackageIdType;
}) => (
  <Table>
    <TableHeader>
      <TableRow>
        <SortHead
          id='statement'
          label='Statement'
          className='w-[30%]'
          {...sort}
        />
        <SortHead
          id='identifier'
          label='Package or project'
          className='w-[22%]'
          {...sort}
        />
        <SortHead id='path' label='Location' className='w-[22%]' {...sort} />
        <TableHead className='w-[18%]'>Matched to licenses</TableHead>
        <TableHead>Status</TableHead>
      </TableRow>
    </TableHeader>
    <TableBody>
      {findings.length === 0 && <EmptyRow columns={5} />}
      {findings.map((finding) => {
        const id = identifierToString(finding.identifier);
        const displayId = getDisplayId(finding, packageIdType);

        return (
          <TableRow
            key={`${id}|${finding.path}|${finding.startLine}|${finding.endLine}|${finding.statement}`}
          >
            <TableCell className='whitespace-normal'>
              {finding.statement}
            </TableCell>
            <TableCell className='whitespace-normal'>
              <Button
                variant='link'
                size='sm'
                className='h-auto p-0 text-left break-all whitespace-normal'
                onClick={() => onSelectPackage(id)}
              >
                {displayId}
              </Button>
            </TableCell>
            <TableCell className='font-mono text-xs break-all whitespace-normal'>
              <div className='flex items-start gap-2'>
                <span>
                  {finding.path}:
                  {formatLineRange(finding.startLine, finding.endLine)}
                </span>
                <SoftwareHeritageLink finding={finding} />
              </div>
            </TableCell>
            <TableCell className='whitespace-normal'>
              {finding.matchedExpressions.length === 0 ? (
                <span className='text-muted-foreground'>-</span>
              ) : (
                <div className='flex flex-col'>
                  {finding.matchedExpressions.map((expression) => (
                    <LicenseExpression
                      key={expression}
                      expression={expression}
                    />
                  ))}
                </div>
              )}
            </TableCell>
            <TableCell>
              {finding.status ? (
                <WithTooltip content={describeCopyrightFindingStatus(finding)}>
                  <Badge
                    className={copyrightFindingStatusClasses[finding.status]}
                  >
                    {copyrightFindingStatusLabels[finding.status]}
                  </Badge>
                </WithTooltip>
              ) : (
                <WithTooltip content='The status is known once the evaluator or the reporter has finished.'>
                  <span className='text-muted-foreground'>Unknown</span>
                </WithTooltip>
              )}
            </TableCell>
          </TableRow>
        );
      })}
    </TableBody>
  </Table>
);
