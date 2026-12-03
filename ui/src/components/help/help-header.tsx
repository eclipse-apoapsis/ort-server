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

import { HelpButton } from '@/components/help/help-button';
import type { HelpTopic } from '@/help/topics';

type HelpHeaderProps = {
  title: string;
  topic: HelpTopic;
};

/**
 * The header of a table column with a help button next to its title. Use it only for columns
 * without a filter, as the filter takes its title from a header that is a string.
 */
export const HelpHeader = ({ title, topic }: HelpHeaderProps) => (
  <div className='flex items-center gap-1'>
    {title}
    <HelpButton topic={topic} />
  </div>
);
