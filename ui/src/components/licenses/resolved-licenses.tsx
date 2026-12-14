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
import type { AppliedLicenseChoice, ResolvedLicenses } from '@/api';
import { HelpButton } from '@/components/help/help-button';
import { SpdxExpressionBadgeGroup } from '@/components/licenses/spdx-expression-badge-group';
import { isEffectiveLicenseUndetermined } from '@/helpers/licenses/resolved-licenses';

type EffectiveLicenseProps = {
  resolvedLicenses: ResolvedLicenses;
};

/**
 * The effective license that ORT resolved for a package or project. The licenses it is determined from are shown by
 * the licenses accordion.
 */
export const EffectiveLicense = ({
  resolvedLicenses,
}: EffectiveLicenseProps) => (
  <div className='flex min-w-0 items-center gap-2 text-sm'>
    <div className='flex shrink-0 items-center gap-1'>
      <div className='text-muted-foreground'>Effective License:</div>
      <HelpButton topic='license-findings#effective-license' />
    </div>
    {resolvedLicenses.effectiveLicense ? (
      <SpdxExpressionBadgeGroup
        expression={resolvedLicenses.effectiveLicense}
      />
    ) : (
      <span className='text-muted-foreground italic'>
        {isEffectiveLicenseUndetermined(resolvedLicenses)
          ? 'Not determined'
          : 'None'}
      </span>
    )}
  </div>
);

const choiceSourceLabels: Record<AppliedLicenseChoice['source'], string> = {
  PACKAGE: 'for this item',
  REPOSITORY: 'for the repository',
};

type AppliedLicenseChoicesProps = {
  choices: AppliedLicenseChoice[];
};

/** The license choices that were applied to the effective license of a package or project, in their order. */
export const AppliedLicenseChoices = ({
  choices,
}: AppliedLicenseChoicesProps) => (
  <ol className='flex flex-col gap-1'>
    {choices.map((choice, index) => (
      <li key={index} className='flex flex-col'>
        <div className='flex flex-wrap items-center gap-1'>
          {choice.given && (
            <>
              <SpdxExpressionBadgeGroup expression={choice.given} />
              <span className='text-muted-foreground'>→</span>
            </>
          )}
          <SpdxExpressionBadgeGroup expression={choice.choice} />
          <span className='text-muted-foreground'>
            (configured {choiceSourceLabels[choice.source]})
          </span>
        </div>
        {choice.comment && (
          <div className='text-muted-foreground'>{choice.comment}</div>
        )}
      </li>
    ))}
  </ol>
);
