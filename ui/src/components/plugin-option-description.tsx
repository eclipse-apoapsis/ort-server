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

import { MarkdownRenderer } from '@/components/markdown-renderer';
import { cn } from '@/lib/utils';

type PluginOptionDescriptionProps = {
  description: string;
  className?: string;
};

/**
 * The description of a plugin option, which ORT plugins write in Markdown. It takes the color of
 * the text around it, and a long link wraps rather than sticks out.
 */
export const PluginOptionDescription = ({
  description,
  className,
}: PluginOptionDescriptionProps) => (
  <MarkdownRenderer
    markdown={description}
    className={cn(
      'max-w-none wrap-break-word text-inherit [&_*]:text-inherit [&_li]:my-0 [&_p]:my-0 [&_p+p]:mt-2 [&_ul]:my-1',
      className
    )}
  />
);
