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

import { useSuspenseQuery } from '@tanstack/react-query';
import { createFileRoute } from '@tanstack/react-router';

import { getRepositoryRunOptions } from '@/api/@tanstack/react-query.gen';
import { EmptyList } from '@/components/data-table/no-results';
import { LoadingIndicator } from '@/components/loading-indicator';
import { Button } from '@/components/ui/button';
import {
  Card,
  CardContent,
  CardDescription,
  CardHeader,
  CardTitle,
} from '@/components/ui/card';
import { config } from '@/config';
import { formatFileSize } from '@/helpers/format-file-size';
import { isSbomReport } from '@/helpers/report-files';
import { useRepositoryPermission } from '@/hooks/use-authorization';
import { useUser } from '@/hooks/use-user.ts';
import { toastError } from '@/lib/toast';

const API_URL = config.API_URL;

const ReportComponent = () => {
  const params = Route.useParams();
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

  const reportFilenames = (ortRun.jobs.reporter?.reportFilenames ?? []).filter(
    (filename) => !isSbomReport(filename)
  );

  if (reportFilenames.length === 0) {
    return (
      <EmptyList
        nextStep={
          canTriggerRun &&
          'Select more formats in "Report formats" for the next run.'
        }
      >
        This run has no reports other than SBOMs.
      </EmptyList>
    );
  }

  return (
    <Card>
      <CardHeader>
        <CardTitle>Other Report Formats</CardTitle>
        <CardDescription>Click the file to download.</CardDescription>
      </CardHeader>
      <CardContent>
        {reportFilenames.map((filename) => {
          const sizesMap = ortRun.jobs.reporter?.reportSizesInBytes;
          const sizeBytes =
            sizesMap && filename in sizesMap ? sizesMap[filename] : undefined;
          return (
            <div key={filename} className='flex flex-col pb-2'>
              <Button
                variant='outline'
                className='h-auto font-semibold whitespace-normal'
                onClick={() => handleDownload(ortRun.id, filename)}
              >
                <div className='break-all'>
                  {filename}
                  <span className='text-muted-foreground ml-2 text-xs font-normal'>
                    {sizeBytes !== undefined
                      ? formatFileSize(sizeBytes)
                      : 'Unknown size'}
                  </span>
                </div>
              </Button>
            </div>
          );
        })}
      </CardContent>
    </Card>
  );
};

export const Route = createFileRoute(
  '/organizations/$orgId/products/$productId/repositories/$repoId/runs/$runIndex/reports/'
)({
  component: ReportComponent,
  pendingComponent: LoadingIndicator,
});
