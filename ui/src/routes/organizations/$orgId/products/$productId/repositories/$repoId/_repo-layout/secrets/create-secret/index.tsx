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

import { zodResolver } from '@hookform/resolvers/zod';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { createFileRoute, useNavigate } from '@tanstack/react-router';
import { Loader2 } from 'lucide-react';
import { useForm } from 'react-hook-form';
import { z } from 'zod';

import {
  getRepositorySecretsInfiniteQueryKey,
  postRepositorySecretMutation,
} from '@/api/@tanstack/react-query.gen';
import { withRepositoryPermission } from '@/components/authorization';
import { PasswordInput } from '@/components/form/password-input';
import { HelpButton } from '@/components/help/help-button';
import { PageHeader, SheetSection } from '@/components/page-header';
import { Button } from '@/components/ui/button';
import { Card, CardContent, CardFooter } from '@/components/ui/card';
import {
  Form,
  FormControl,
  FormField,
  FormItem,
  FormLabel,
  FormMessage,
} from '@/components/ui/form';
import { Input } from '@/components/ui/input';
import { UnsavedChangesGuard } from '@/components/unsaved-changes-guard';
import { ApiError } from '@/lib/api-error';
import { toast, toastError } from '@/lib/toast';

const formSchema = z.object({
  name: z.string().trim().min(1),
  value: z.string(),
  description: z.string().optional(),
});

const CreateRepositorySecretPage = () => {
  const navigate = useNavigate();
  const params = Route.useParams();
  const queryClient = useQueryClient();

  const { mutateAsync, isPending } = useMutation({
    ...postRepositorySecretMutation(),
    onSuccess(data) {
      // The secrets selects keep their lists for a long time, so that they offer the new one.
      queryClient.invalidateQueries({
        queryKey: getRepositorySecretsInfiniteQueryKey({
          path: { repositoryId: Number.parseInt(params.repoId) },
        }),
      });
      toast.info('Create Repository Secret', {
        description: `New repository secret "${data.name}" created successfully.`,
      });
      navigate({
        to: '/organizations/$orgId/products/$productId/repositories/$repoId/secrets',
        params: {
          orgId: params.orgId,
          productId: params.productId,
          repoId: params.repoId,
        },
      });
    },
    onError(error: ApiError) {
      toastError(error.message, error);
    },
  });

  const form = useForm<z.infer<typeof formSchema>>({
    resolver: zodResolver(formSchema),
    defaultValues: {
      name: '',
      value: '',
    },
  });

  async function onSubmit(values: z.infer<typeof formSchema>) {
    await mutateAsync({
      path: {
        repositoryId: Number.parseInt(params.repoId),
      },
      body: {
        name: values.name,
        value: values.value,
        description: values.description,
      },
    });
  }

  return (
    <div className='flex flex-col gap-8'>
      <PageHeader
        title='New secret'
        adornment={<HelpButton topic='secrets' />}
      />
      <SheetSection title='Secret details'>
        <Card className='max-w-2xl'>
          <Form {...form}>
            <UnsavedChangesGuard control={form.control} />
            <form
              onSubmit={form.handleSubmit(onSubmit)}
              className='flex flex-col gap-6'
            >
              <CardContent className='flex flex-col gap-5'>
                <FormField
                  control={form.control}
                  name='name'
                  render={({ field }) => (
                    <FormItem>
                      <div className='flex items-center gap-1'>
                        <FormLabel>Name</FormLabel>
                        <HelpButton topic='secrets#name' />
                      </div>
                      <FormControl autoFocus>
                        <Input {...field} />
                      </FormControl>
                      <FormMessage />
                    </FormItem>
                  )}
                />
                <FormField
                  control={form.control}
                  name='value'
                  render={({ field }) => (
                    <FormItem>
                      <div className='flex items-center gap-1'>
                        <FormLabel>Value</FormLabel>
                        <HelpButton topic='secrets#value' />
                      </div>
                      <FormControl>
                        <PasswordInput {...field} />
                      </FormControl>
                      <FormMessage />
                    </FormItem>
                  )}
                />
                <FormField
                  control={form.control}
                  name='description'
                  render={({ field }) => (
                    <FormItem>
                      <FormLabel>Description</FormLabel>
                      <FormControl>
                        <Input {...field} placeholder='(optional)' />
                      </FormControl>
                      <FormMessage />
                    </FormItem>
                  )}
                />
              </CardContent>
              <CardFooter>
                <Button type='submit' disabled={isPending}>
                  {isPending ? (
                    <>
                      <span className='sr-only'>
                        Creating repository secret...
                      </span>
                      <Loader2 size={16} className='mx-3 animate-spin' />
                    </>
                  ) : (
                    'Create'
                  )}
                </Button>
              </CardFooter>
            </form>
          </Form>
        </Card>
      </SheetSection>
    </div>
  );
};

export const Route = createFileRoute(
  '/organizations/$orgId/products/$productId/repositories/$repoId/_repo-layout/secrets/create-secret/'
)({
  // Creating a secret needs write permission, while the secrets list needs only read permission.
  component: withRepositoryPermission(
    'WRITE_SECRETS',
    CreateRepositorySecretPage
  ),
});
