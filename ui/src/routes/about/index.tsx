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
import { createFileRoute, Link } from '@tanstack/react-router';
import { ExternalLink } from 'lucide-react';
import { Fragment } from 'react';

import { getVersionsOptions } from '@/api/@tanstack/react-query.gen';
import { PageHeader, SheetSection } from '@/components/page-header';
import { Badge } from '@/components/ui/badge';
import { ORT_SERVER_GITHUB_RELEASES_BASE_URL } from '@/lib/constants';

export const About = () => {
  const { data: versionData } = useSuspenseQuery({
    ...getVersionsOptions(),
  });

  // Check if the ORT Server version is a release candidate (RC) version
  // by looking for the '-RC.' substring in the version string.
  // If it is, use the latest release download URL.
  // Otherwise, use the specific version download URL.
  const ortServerVersion = versionData['ORT Server'];
  const isVersionCandidate = ortServerVersion?.includes('-RC.');
  const baseUrl = isVersionCandidate
    ? `${ORT_SERVER_GITHUB_RELEASES_BASE_URL}/latest/download`
    : `${ORT_SERVER_GITHUB_RELEASES_BASE_URL}/download/${ortServerVersion}`;

  const ortServerVersionInfo = {
    label: 'ORT Server',
    version: ortServerVersion,
    releaseUrl: `${ORT_SERVER_GITHUB_RELEASES_BASE_URL}/tag/${ortServerVersion}`,
    homepageUrl: 'https://eclipse-apoapsis.github.io/ort-server/',
  };

  const ortCoreVersion = versionData['ORT Core'];
  const ortCoreVersionInfo = {
    label: 'ORT Core',
    version: ortCoreVersion,
    releaseUrl: `https://github.com/oss-review-toolkit/ort/releases/tag/${ortCoreVersion}`,
    homepageUrl: 'https://oss-review-toolkit.org/',
  };

  return (
    <div className='flex flex-col gap-8'>
      <PageHeader title='About' />
      <SheetSection title='Version Information'>
        <div className='grid grid-cols-[7.5rem_1fr] gap-x-8 gap-y-1'>
          {[ortServerVersionInfo, ortCoreVersionInfo].map((info) => (
            <Fragment key={info.label}>
              <div className='text-muted-foreground font-semibold'>
                <div className='flex items-center'>
                  {info.label}
                  <Link
                    to={info.homepageUrl}
                    target='_blank'
                    rel='noopener noreferrer'
                    className='ml-1 inline-block'
                  >
                    <ExternalLink className='h-4 w-4' />
                  </Link>
                </div>
              </div>
              <Link
                to={info.releaseUrl}
                className='link'
                target='_blank'
                rel='noopener noreferrer'
              >
                {info.version}
              </Link>
            </Fragment>
          ))}
        </div>
      </SheetSection>
      <SheetSection title='ORT Server Client (osc) Download'>
        <div className='grid grid-cols-[7.5rem_1fr] gap-x-8 gap-y-1'>
          <div className='text-muted-foreground font-semibold'>Linux</div>
          <a
            href={`${baseUrl}/osc-cli-linux-x64.tar.gz`}
            className='link'
            target='_blank'
            rel='noopener noreferrer'
          >
            osc-cli-linux-x64
          </a>
          <div className='text-muted-foreground flex items-center gap-2 font-semibold whitespace-nowrap'>
            macOS
            <Badge variant='secondary' className='mt-0.5 px-1.5 font-mono'>
              ARM64
            </Badge>
          </div>
          <a
            href={`${baseUrl}/osc-cli-macos-arm64.tar.gz`}
            className='link'
            target='_blank'
            rel='noopener noreferrer'
          >
            osc-cli-macos-arm64
          </a>
          <div className='text-muted-foreground font-semibold'>Windows</div>
          <a
            href={`${baseUrl}/osc-cli-windows-x64.zip`}
            className='link'
            target='_blank'
            rel='noopener noreferrer'
          >
            osc-cli-windows-x64
          </a>
        </div>
      </SheetSection>
    </div>
  );
};

export const Route = createFileRoute('/about/')({
  component: About,
});
