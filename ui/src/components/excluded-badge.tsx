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
import { Badge } from '@/components/ui/badge';
import {
  Tooltip,
  TooltipContent,
  TooltipTrigger,
} from '@/components/ui/tooltip';

type ExcludedBadgeProps = {
  /** The kind of item that is excluded, as used in the explanation. */
  itemName: 'package' | 'project';
};

/** A badge that marks a package or project as excluded by the includes and excludes of its run. */
export const ExcludedBadge = ({ itemName }: ExcludedBadgeProps) => (
  <Tooltip>
    <TooltipTrigger>
      <Badge variant='small' className='bg-muted-foreground text-background'>
        EXCLUDED
      </Badge>
    </TooltipTrigger>
    <TooltipContent>
      This {itemName} is excluded by the run's include and exclude rules.
    </TooltipContent>
  </Tooltip>
);
