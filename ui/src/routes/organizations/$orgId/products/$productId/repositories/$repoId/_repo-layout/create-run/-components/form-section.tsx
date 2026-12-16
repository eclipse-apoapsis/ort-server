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

import { ChevronRight } from 'lucide-react';
import { useId, useState, type ReactNode } from 'react';
import {
  get,
  useFormContext,
  useFormState,
  useWatch,
  type Control,
  type FieldPath,
  type FieldPathByValue,
} from 'react-hook-form';

import { useRevealFieldRequest } from '@/components/form/reveal-field';
import { HelpButton } from '@/components/help/help-button';
import { Button } from '@/components/ui/button';
import {
  FormControl,
  FormDescription,
  FormField,
  FormItem,
  FormLabel,
} from '@/components/ui/form';
import { Switch } from '@/components/ui/switch';
import type { HelpTopic } from '@/help/topics';
import { cn } from '@/lib/utils';
import {
  JOB_COLORS,
  SECTION_LABELS,
  sectionDomId,
  sectionHeadingId,
  type JobSectionId,
  type SectionId,
} from './form-sections';
import type { CreateRunFormValues } from './run-schema';

type FormControlOf = Control<CreateRunFormValues>;

/** A boolean field shown as a switch with its label and a one-sentence description. */
export const SwitchField = ({
  control,
  name,
  label,
  description,
}: {
  control: FormControlOf;
  name: FieldPathByValue<CreateRunFormValues, boolean>;
  label: string;
  description: ReactNode;
}) => (
  <FormField
    control={control}
    name={name}
    render={({ field }) => (
      <FormItem className='flex flex-row items-center justify-between gap-4 rounded-xs border px-4 py-3'>
        <div className='flex flex-col gap-1'>
          <FormLabel>{label}</FormLabel>
          <FormDescription>{description}</FormDescription>
        </div>
        <FormControl>
          <Switch
            ref={field.ref}
            checked={field.value}
            onCheckedChange={field.onChange}
          />
        </FormControl>
      </FormItem>
    )}
  />
);

type SectionHeaderProps = {
  section: SectionId;
  title: string;
  summary: ReactNode;
  help?: HelpTopic;
  marker?: ReactNode;
  actions?: ReactNode;
};

const SectionHeader = ({
  section,
  title,
  summary,
  help,
  marker,
  actions,
}: SectionHeaderProps) => (
  <div className='flex items-start gap-3'>
    {marker}
    <div className='flex min-w-0 flex-1 flex-col gap-0.5'>
      <div className='flex items-center gap-1'>
        {/* The heading takes the focus only to lead a screen reader and the page to the
            section. It is not a control, so it shows no focus ring. */}
        <h2
          id={sectionHeadingId(section)}
          tabIndex={-1}
          className='text-md font-semibold outline-none'
        >
          {title}
        </h2>
        {help && <HelpButton topic={help} />}
      </div>
      <p
        className='text-muted-foreground truncate text-xs'
        title={typeof summary === 'string' ? summary : undefined}
      >
        {summary}
      </p>
    </div>
    {actions && (
      <div className='flex shrink-0 items-center gap-3'>{actions}</div>
    )}
  </div>
);

const sectionClassName = 'flex scroll-mt-16 flex-col gap-5 border-t pt-6';

/** A section of the run form with a heading and a summary of its values. */
export const FormSection = ({
  section,
  title = SECTION_LABELS[section],
  summary,
  help,
  children,
}: {
  section: SectionId;
  title?: string;
  summary: ReactNode;
  help?: HelpTopic;
  children: ReactNode;
}) => (
  <section
    id={sectionDomId(section)}
    aria-labelledby={sectionHeadingId(section)}
    className={sectionClassName}
  >
    <SectionHeader
      section={section}
      title={title}
      summary={summary}
      help={help}
    />
    {children}
  </section>
);

type JobSectionProps = {
  control: FormControlOf;
  job: JobSectionId;
  /** The summary of the values of the job, shown while the job is enabled. */
  summary: ReactNode;
  /** The job always runs, so its switch cannot be turned off. */
  alwaysEnabled?: boolean;
  children: ReactNode;
};

/**
 * A job section of the run form. Its header holds the switch that enables the job. While the job
 * is disabled, the section collapses to its header; its settings can still be shown, and they are
 * always shown while they have validation errors.
 */
export const JobSection = ({
  control,
  job,
  summary,
  alwaysEnabled = false,
  children,
}: JobSectionProps) => {
  const bodyId = useId();
  const enabledName = `jobConfigs.${job}.enabled` as const;
  const enabled = useWatch({ control, name: enabledName });
  // Read the errors from the form state of this render: React Hook Form changes the errors
  // object in place, so a value derived from the object alone would not update.
  const formState = useFormState({ control, name: `jobConfigs.${job}` });
  const hasErrors = get(formState.errors, `jobConfigs.${job}`) !== undefined;
  const { trigger } = useFormContext<CreateRunFormValues>();
  const [revealed, setRevealed] = useState(false);
  const showSettings = enabled || revealed || hasErrors;

  return (
    <section
      id={sectionDomId(job)}
      aria-labelledby={sectionHeadingId(job)}
      className={sectionClassName}
    >
      <SectionHeader
        section={job}
        title={SECTION_LABELS[job]}
        summary={enabled ? summary : 'Not included in this run'}
        help={`runs#${job}`}
        marker={
          <span
            aria-hidden
            className={cn(
              'mt-2 size-2 shrink-0',
              JOB_COLORS[job],
              !enabled && 'opacity-30'
            )}
          />
        }
        actions={
          <>
            {!enabled && !hasErrors && (
              <Button
                type='button'
                variant='ghost'
                size='sm'
                aria-expanded={revealed}
                aria-controls={revealed ? bodyId : undefined}
                onClick={() => setRevealed(!revealed)}
              >
                {revealed ? 'Hide settings' : 'Show settings'}
              </Button>
            )}
            <FormField
              control={control}
              name={enabledName}
              render={({ field }) => (
                <Switch
                  ref={field.ref}
                  aria-labelledby={sectionHeadingId(job)}
                  className='mt-0.5'
                  checked={field.value}
                  disabled={alwaysEnabled}
                  onCheckedChange={(checked) => {
                    field.onChange(checked);
                    setRevealed(false);
                    // After a failed start, the errors of a job that is switched off go away,
                    // and a job that depends on it is checked again.
                    if (formState.isSubmitted) void trigger('jobConfigs');
                  }}
                />
              )}
            />
          </>
        }
      />
      {showSettings && (
        <div id={bodyId} className='flex min-w-0 flex-col gap-6 pl-5'>
          {children}
        </div>
      )}
    </section>
  );
};

/**
 * A disclosure for the rarely changed fields of a section. It opens by itself when one of the
 * fields in it gets a validation error, or when one of them is asked for.
 */
export const MoreOptions = ({
  control,
  names,
  defaultOpen = false,
  children,
}: {
  control: FormControlOf;
  /** The form paths of the fields inside, to open the disclosure on their errors. */
  names: FieldPath<CreateRunFormValues>[];
  defaultOpen?: boolean;
  children: ReactNode;
}) => {
  const contentId = useId();
  const formState = useFormState({ control, name: names });
  const hasErrors = names.some(
    (name) => get(formState.errors, name) !== undefined
  );
  const [open, setOpen] = useState(defaultOpen || hasErrors);
  // Errors open the fields when they show up and on each failed start. The fields then stay open
  // while the errors are fixed, so that the field being typed into does not go away, but they can
  // still be closed.
  const errorKey = hasErrors ? formState.submitCount : undefined;
  const [openedForErrors, setOpenedForErrors] = useState(errorKey);
  if (errorKey !== openedForErrors) {
    setOpenedForErrors(errorKey);
    if (errorKey !== undefined) setOpen(true);
  }
  // A field inside is asked for, for example from the list of errors.
  const revealKey = useRevealFieldRequest(names)?.id;
  const [openedForReveal, setOpenedForReveal] = useState(revealKey);
  if (revealKey !== openedForReveal) {
    setOpenedForReveal(revealKey);
    if (revealKey !== undefined) setOpen(true);
  }

  return (
    <div className='flex flex-col gap-6'>
      <Button
        type='button'
        variant='ghost'
        size='sm'
        className='-ml-2 w-fit'
        aria-expanded={open}
        aria-controls={open ? contentId : undefined}
        onClick={() => setOpen(!open)}
      >
        <ChevronRight
          className={cn(
            'transition-transform duration-150 motion-reduce:transition-none',
            open && 'rotate-90'
          )}
        />
        More options
      </Button>
      {open && (
        <div id={contentId} className='flex flex-col gap-6'>
          {children}
        </div>
      )}
    </div>
  );
};
