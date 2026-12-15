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

import { zodResolver } from '@hookform/resolvers/zod';
import { useMutation, useSuspenseQuery } from '@tanstack/react-query';
import { createFileRoute, useNavigate } from '@tanstack/react-router';
import { Loader2 } from 'lucide-react';
import { useForm } from 'react-hook-form';
import { z } from 'zod';

import {
  getRepositoryInfrastructureServiceOptions,
  patchRepositoryInfrastructureServiceMutation,
} from '@/api/@tanstack/react-query.gen';
import { withRepositoryPermission } from '@/components/authorization';
import { MultiSelectField } from '@/components/form/multi-select-field.tsx';
import { HelpButton } from '@/components/help/help-button';
import { LoadingIndicator } from '@/components/loading-indicator.tsx';
import { PageHeader, SheetSection } from '@/components/page-header';
import { SecretSelect } from '@/components/secret-select';
import { Button } from '@/components/ui/button.tsx';
import { Card, CardContent, CardFooter } from '@/components/ui/card.tsx';
import {
  Form,
  FormControl,
  FormDescription,
  FormField,
  FormItem,
  FormLabel,
  FormMessage,
} from '@/components/ui/form.tsx';
import { Input } from '@/components/ui/input.tsx';
import { UnsavedChangesGuard } from '@/components/unsaved-changes-guard';
import { ApiError } from '@/lib/api-error';
import { toast, toastError } from '@/lib/toast';

const formSchema = z.object({
  name: z.string().optional(),
  url: z.url(),
  description: z.string().optional(),
  usernameSecretRef: z.string(),
  passwordSecretRef: z.string(),
  credentialsTypes: z.array(
    z.enum(['NETRC_FILE', 'GIT_CREDENTIALS_FILE', 'NO_AUTHENTICATION'])
  ),
});

type FormSchema = z.infer<typeof formSchema>;

const EditInfrastructureServicePage = () => {
  const navigate = useNavigate();
  const params = Route.useParams();
  const permissions = Route.useRouteContext().permissions;

  const { data: service } = useSuspenseQuery({
    ...getRepositoryInfrastructureServiceOptions({
      path: {
        repositoryId: Number.parseInt(params.repoId),
        serviceName: params.serviceName,
      },
    }),
  });

  const { mutateAsync, isPending } = useMutation({
    ...patchRepositoryInfrastructureServiceMutation(),
    onSuccess(data) {
      toast.info('Edit Infrastructure Service', {
        description: `Infrastructure service "${data.name}" has been updated successfully.`,
      });
      navigate({
        to: '/organizations/$orgId/products/$productId/repositories/$repoId/infrastructure-services',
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

  const form = useForm<FormSchema>({
    resolver: zodResolver(formSchema),
    values: {
      name: service.name,
      url: service.url,
      description: service.description ?? undefined,
      usernameSecretRef: service.usernameSecretRef,
      passwordSecretRef: service.passwordSecretRef,
      credentialsTypes: service.credentialsTypes ?? [],
    },
  });

  const onSubmit = async (values: FormSchema) => {
    await mutateAsync({
      path: {
        repositoryId: Number.parseInt(params.repoId),
        serviceName: params.serviceName,
      },
      body: {
        url: values.url,
        description: values.description,
        usernameSecretRef: values.usernameSecretRef,
        passwordSecretRef: values.passwordSecretRef,
        credentialsTypes: values.credentialsTypes,
      },
    });
  };

  return (
    <div className='flex flex-col gap-8'>
      <PageHeader
        title='Edit infrastructure service'
        adornment={<HelpButton topic='infrastructure-services' />}
      />
      <SheetSection title='Service details'>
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
                      <FormLabel>Name</FormLabel>
                      <FormControl>
                        <Input {...field} />
                      </FormControl>
                      <FormDescription>
                        The name of the infrastructure service (cannot be
                        changed).
                      </FormDescription>
                      <FormMessage />
                    </FormItem>
                  )}
                  disabled
                />
                <FormField
                  control={form.control}
                  name='url'
                  render={({ field }) => (
                    <FormItem>
                      <div className='flex items-center gap-1'>
                        <FormLabel>URL Prefix</FormLabel>
                        <HelpButton topic='infrastructure-services#url' />
                      </div>
                      <FormControl autoFocus>
                        <Input {...field} type='url' />
                      </FormControl>
                      <FormDescription>
                        The URL prefix to match against the service's URL
                      </FormDescription>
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
                      <FormDescription>
                        The description of the infrastructure service.
                      </FormDescription>
                      <FormMessage />
                    </FormItem>
                  )}
                />
                <FormField
                  control={form.control}
                  name='usernameSecretRef'
                  render={({ field }) => (
                    <FormItem>
                      <div className='flex items-center gap-1'>
                        <FormLabel>Username Secret</FormLabel>
                        <HelpButton topic='infrastructure-services#username-secret-ref' />
                      </div>
                      <SecretSelect
                        value={field.value}
                        onChange={field.onChange}
                        placeholder='Select an existing username secret from the list'
                        orgId={params.orgId}
                        productId={params.productId}
                        repositoryId={params.repoId}
                        permissions={permissions}
                      />
                      <FormDescription>
                        The name of the secret that contains the username of the
                        credentials for the infrastructure service. Please note
                        that the secret first needs to be created in order to
                        use it here.
                      </FormDescription>
                      <FormMessage />
                    </FormItem>
                  )}
                />
                <FormField
                  control={form.control}
                  name='passwordSecretRef'
                  render={({ field }) => (
                    <FormItem>
                      <div className='flex items-center gap-1'>
                        <FormLabel>Password Secret</FormLabel>
                        <HelpButton topic='infrastructure-services#password-secret-ref' />
                      </div>
                      <SecretSelect
                        value={field.value}
                        onChange={field.onChange}
                        placeholder='Select an existing password secret from the list'
                        orgId={params.orgId}
                        productId={params.productId}
                        repositoryId={params.repoId}
                        permissions={permissions}
                      />
                      <FormDescription>
                        The name of the secret that contains the password of the
                        credentials for the infrastructure service. Please note
                        that the secret first needs to be created in order to
                        use it here.
                      </FormDescription>
                      <FormMessage />
                    </FormItem>
                  )}
                />
                <MultiSelectField
                  form={form}
                  name='credentialsTypes'
                  label='Add Credentials To Files'
                  description='Choose the configuration files that external tools read the credentials of the service from.'
                  helpTopic='infrastructure-services#credentials-types'
                  options={[
                    {
                      id: 'NETRC_FILE',
                      label: 'Netrc File',
                    },
                    {
                      id: 'GIT_CREDENTIALS_FILE',
                      label: 'Git Credentials File',
                    },
                    {
                      id: 'NO_AUTHENTICATION',
                      label: 'Do not use for authentication',
                    },
                  ]}
                  className='mt-4!'
                />
              </CardContent>
              <CardFooter>
                <Button
                  type='button'
                  className='m-1'
                  variant='outline'
                  onClick={() =>
                    navigate({
                      to: '/organizations/$orgId/products/$productId/repositories/$repoId/infrastructure-services',
                      params: {
                        orgId: params.orgId,
                        productId: params.productId,
                        repoId: params.repoId,
                      },
                    })
                  }
                  disabled={isPending}
                >
                  Cancel
                </Button>
                <Button type='submit' disabled={isPending}>
                  {isPending ? (
                    <>
                      <span className='sr-only'>
                        Editing infrastructure service...
                      </span>
                      <Loader2 size={16} className='mx-3 animate-spin' />
                    </>
                  ) : (
                    'Submit'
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
  '/organizations/$orgId/products/$productId/repositories/$repoId/_repo-layout/infrastructure-services/$serviceName/edit/'
)({
  loader: async ({ context: { queryClient }, params }) => {
    await queryClient.ensureQueryData({
      ...getRepositoryInfrastructureServiceOptions({
        path: {
          repositoryId: Number.parseInt(params.repoId),
          serviceName: params.serviceName,
        },
      }),
    });
  },
  // Editing an infrastructure service needs write permission, while the list needs only read
  // permission.
  component: withRepositoryPermission('WRITE', EditInfrastructureServicePage),
  pendingComponent: LoadingIndicator,
});
