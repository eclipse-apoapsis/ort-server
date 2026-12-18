/*
 * Copyright (C) 2025 The ORT Server Authors (See <https://github.com/eclipse-apoapsis/ort-server/blob/main/NOTICE>)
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

import { useSuspenseQuery } from '@tanstack/react-query';
import { createFileRoute } from '@tanstack/react-router';
import { Download } from 'lucide-react';

import { getRepositoryRunOptions } from '@/api/@tanstack/react-query.gen';
import CycloneDXDark from '@/assets/cyclonedx-logo-black.svg';
import CycloneDXLight from '@/assets/cyclonedx-logo-white.svg';
import SPDX from '@/assets/spdx-logo-color.svg';
import { EmptyList } from '@/components/data-table/no-results';
import { LoadingIndicator } from '@/components/loading-indicator';
import { useTheme } from '@/components/theme-provider-context';
import { Button } from '@/components/ui/button';
import { Card, CardContent, CardHeader } from '@/components/ui/card';
import {
  Tooltip,
  TooltipContent,
  TooltipTrigger,
} from '@/components/ui/tooltip';
import { config } from '@/config';
import { formatFileSize } from '@/helpers/format-file-size';
import { useRepositoryPermission } from '@/hooks/use-authorization';
import { useUser } from '@/hooks/use-user.ts';
import { toastError } from '@/lib/toast';

const API_URL = config.API_URL;

const SBOMComponent = () => {
  const params = Route.useParams();
  // For CycloneDX, no SVG logo was found which would adapt to the color
  // theme automatically. Two different logos are provided instead in
  // https://cyclonedx.org/about/branding/ and the correct one is selected
  // based on the current mode.
  const { mode } = useTheme();
  const { user } = useUser();
  const { isAllowed: canTriggerRun } = useRepositoryPermission(
    Number.parseInt(params.repoId),
    'TRIGGER_ORT_RUN'
  );

  const { data: ortRun } = useSuspenseQuery({
    ...getRepositoryRunOptions({
      path: {
        repositoryId: Number.parseInt(params.repoId),
        ortRunIndex: Number.parseInt(params.runIndex),
      },
    }),
  });

  const downloadZipFile = async ({
    runId,
    fileName,
  }: {
    runId: number;
    fileName: string;
  }) => {
    await fetch(`${API_URL}/api/v1/runs/${runId}/reporter/${fileName}`, {
      headers: {
        Authorization: `Bearer ${user?.access_token}`,
      },
    })
      .then(async (response) => {
        // Check if the response status is not in the 2xx range
        if (!response.ok) {
          toastError('Unable to download report', new Error());
          return;
        }

        // Convert the response to a Blob
        const blob = await response.blob();
        // Create a temporary URL for the Blob
        const url = window.URL.createObjectURL(blob);
        // Create an anchor element
        const a = document.createElement('a');
        a.href = url;
        a.download = fileName;
        // Programmatically trigger a click event on the anchor element
        a.click();
        // Clean up by revoking the URL
        window.URL.revokeObjectURL(url);
      })
      .catch((error: unknown) => {
        toastError('Unable to download report', error);
      });
  };

  async function handleDownload(runId: number, filename: string) {
    await downloadZipFile({
      runId: runId,
      fileName: filename,
    });
  }

  const spdxReports = ortRun.jobs.reporter?.reportFilenames?.filter(
    (filename) => filename.toLowerCase().includes('spdx')
  );

  const cycloneDxReports = ortRun.jobs.reporter?.reportFilenames?.filter(
    (filename) => filename.toLowerCase().includes('cyclonedx')
  );

  const sizesMap = ortRun.jobs.reporter?.reportSizesInBytes;

  const systemMode = window.matchMedia('(prefers-color-scheme: dark)').matches
    ? 'dark'
    : 'light';

  if (!spdxReports?.length && !cycloneDxReports?.length) {
    return (
      <EmptyList
        nextStep={
          canTriggerRun &&
          'Select CycloneDX or SPDX in "Report formats" for the next run.'
        }
      >
        This run has no SBOMs.
      </EmptyList>
    );
  }

  return (
    <div className='flex flex-col gap-4'>
      <div className='grid grid-cols-2 gap-4'>
        <Card>
          <CardHeader className='text-center'>
            <a
              href='https://cyclonedx.org/'
              target='_blank'
              rel='noopener noreferrer'
            >
              <Tooltip>
                <TooltipTrigger>
                  <img
                    alt='CycloneDX'
                    src={
                      mode === 'dark' ||
                      (mode === 'system' && systemMode === 'dark')
                        ? CycloneDXLight
                        : CycloneDXDark
                    }
                    width={230}
                  />
                </TooltipTrigger>
                <TooltipContent>Click to visit the homepage</TooltipContent>
              </Tooltip>
            </a>
          </CardHeader>
          <div className='flex justify-around gap-2 pb-6'>
            {cycloneDxReports && cycloneDxReports.length > 0
              ? cycloneDxReports.map((filename) => {
                  const sizeBytes =
                    sizesMap && filename in sizesMap
                      ? sizesMap[filename]
                      : undefined;
                  const format = filename.includes('json') ? 'JSON' : 'XML';
                  const sizeLabel =
                    sizeBytes !== undefined
                      ? formatFileSize(sizeBytes)
                      : 'Unknown size';
                  return (
                    <Tooltip key={filename}>
                      <TooltipTrigger asChild>
                        <div>
                          <Button
                            variant='outline'
                            className='h-auto font-semibold whitespace-normal'
                            onClick={() => handleDownload(ortRun.id, filename)}
                          >
                            <Download />
                            {format}
                            <span className='text-muted-foreground text-xs font-normal'>
                              {sizeLabel}
                            </span>
                          </Button>
                        </div>
                      </TooltipTrigger>
                      <TooltipContent>
                        Click to download in {format} format
                      </TooltipContent>
                    </Tooltip>
                  );
                })
              : 'No CycloneDX reports available.'}
          </div>

          <CardContent className='text-muted-foreground text-sm'>
            <a
              href='https://cyclonedx.org/'
              target='_blank'
              rel='noopener noreferrer'
            >
              CycloneDX
            </a>{' '}
            is a standard format for creating software Bill of Materials (SBOMs)
            to improve software supply chain transparency and security.
          </CardContent>
        </Card>
        <Card>
          <CardHeader className='text-center'>
            <a
              href='https://spdx.dev/'
              target='_blank'
              rel='noopener noreferrer'
            >
              <Tooltip>
                <TooltipTrigger>
                  <img alt='SPDX' src={SPDX} width={150} />
                </TooltipTrigger>
                <TooltipContent>Click to visit the homepage</TooltipContent>
              </Tooltip>
            </a>
          </CardHeader>
          <div className='flex justify-around gap-2 pb-6'>
            {spdxReports && spdxReports.length > 0
              ? spdxReports.map((filename) => {
                  const sizeBytes =
                    sizesMap && filename in sizesMap
                      ? sizesMap[filename]
                      : undefined;
                  const format = filename.includes('json') ? 'JSON' : 'YAML';
                  const sizeLabel =
                    sizeBytes !== undefined
                      ? formatFileSize(sizeBytes)
                      : 'Unknown size';
                  return (
                    <Tooltip key={filename}>
                      <TooltipTrigger asChild>
                        <div>
                          <Button
                            variant='outline'
                            className='h-auto font-semibold whitespace-normal'
                            onClick={() => handleDownload(ortRun.id, filename)}
                          >
                            <Download />
                            {format}
                            <span className='text-muted-foreground text-xs font-normal'>
                              {sizeLabel}
                            </span>
                          </Button>
                        </div>
                      </TooltipTrigger>
                      <TooltipContent>
                        Click to download in {format} format
                      </TooltipContent>
                    </Tooltip>
                  );
                })
              : 'No SPDX reports available.'}
          </div>

          <CardContent className='text-muted-foreground text-sm'>
            <a
              href='https://spdx.dev/'
              target='_blank'
              rel='noopener noreferrer'
            >
              System Package Data Exchange (SPDX)
            </a>{' '}
            is an open standard capable of representing systems with software
            components as SBOMs (Software Bill of Materials).
          </CardContent>
        </Card>
      </div>
    </div>
  );
};

export const Route = createFileRoute(
  '/organizations/$orgId/products/$productId/repositories/$repoId/runs/$runIndex/sbom/'
)({
  component: SBOMComponent,
  pendingComponent: LoadingIndicator,
});
