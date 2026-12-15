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

import { Link, type LinkOptions } from '@tanstack/react-router';
import type { ReactNode } from 'react';

import { Button } from '@/components/ui/button';

type NoResultsProps = {
  /** Whether filters narrow the rows, so that they, not the collection, may be why it is empty. */
  filtersActive: boolean;
  /** The link to the same page without the filters of the table. */
  clearFiltersOptions?: LinkOptions;
  /** What to say about an empty collection. */
  children?: ReactNode;
};

/**
 * The content of an empty table: filters that match nothing say so and offer to clear them,
 * while an empty collection shows what the page says about it.
 */
export const NoResults = ({
  filtersActive,
  clearFiltersOptions,
  children,
}: NoResultsProps) => {
  if (filtersActive) {
    return (
      <div className='flex flex-col items-center gap-2'>
        <div className='text-muted-foreground text-sm'>
          Nothing matches the current filters.
        </div>
        {clearFiltersOptions && (
          <Button asChild variant='outline' size='sm'>
            <Link {...clearFiltersOptions}>Clear filters</Link>
          </Button>
        )}
      </div>
    );
  }

  return (
    children ?? (
      <div className='text-muted-foreground text-sm'>Nothing to show.</div>
    )
  );
};

type EmptyListProps = {
  /** What is missing, such as "No secrets yet." */
  children: ReactNode;
  /** How to add one, shown only to a user who may. */
  nextStep?: ReactNode;
};

/** The content of an empty list: what is missing and, when the user may take it, the next step. */
export const EmptyList = ({ children, nextStep }: EmptyListProps) => (
  <div className='text-muted-foreground text-sm'>
    {children}
    {nextStep && <> {nextStep}</>}
  </div>
);
