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

import z from 'zod';

import {
  zJobs,
  zOrtRunStatus,
  zRepository,
  zSeverity,
  zVulnerabilityRating,
} from '@/api/zod.gen';
import { asOptionalField } from '@/components/form/as-optional-field';

export const createUserFormSchema = z.object({
  username: z.string().trim().min(1),
  firstName: asOptionalField(z.string().min(1)),
  lastName: asOptionalField(z.string().min(1)),
  email: asOptionalField(z.email()),
  password: z.string().min(1, { error: 'A password is required.' }),
  temporary: z.boolean(),
  organizations: z.array(z.object({ value: z.string(), label: z.string() })),
});

export type CreateUserFormValues = z.infer<typeof createUserFormSchema>;

export const repositoryFormSchema = zRepository
  .pick({
    description: true,
    name: true,
    type: true,
  })
  .extend({ url: z.url({ protocol: /^https?$/ }) });

export type RepositoryFormValues = z.infer<typeof repositoryFormSchema>;

export const createRepositoryFormSchema = repositoryFormSchema
  .extend({
    username: z
      .string()
      .refine((value) => value.length === 0 || value.trim().length > 0, {
        message: 'A username cannot consist only of whitespace.',
      }),
    password: z
      .string()
      .refine((value) => value.length === 0 || value.trim().length > 0, {
        message:
          'A password or personal access token cannot consist only of whitespace.',
      }),
  })
  .superRefine((values, ctx) => {
    if (values.username && !values.password) {
      ctx.addIssue({
        code: 'custom',
        path: ['password'],
        message:
          'A password or personal access token is required for the username.',
      });
    }

    if (!values.username && values.password) {
      ctx.addIssue({
        code: 'custom',
        path: ['username'],
        message:
          'A username is required for the password or personal access token.',
      });
    }
  });

export type CreateRepositoryFormValues = z.infer<
  typeof createRepositoryFormSchema
>;

// Schema to validate that a string is a valid regular expression.
export const regexSchema = z
  .object({
    value: z.string().superRefine((val, ctx) => {
      try {
        new RegExp(val);
      } catch (error) {
        if (error instanceof SyntaxError && error.message) {
          ctx.addIssue({
            code: 'custom',
            message:
              error.message.charAt(0).toUpperCase() + error.message.slice(1), // capitalize first letter
          });
        } else {
          ctx.addIssue({
            code: 'custom',
            message: 'Invalid regular expression', // fallback message
          });
        }
      }
    }),
  })
  .optional();

// Enum schema for roles assigned to users at all hierarchy levels.
export const roleSchema = z.enum(['READER', 'WRITER', 'ADMIN']);

// Enum schema and type for the resolved statuses of issues, vulnerabilites, and rule violations
export const itemResolvedSchema = z.enum(['Resolved', 'Unresolved']);
export type ItemResolved = z.infer<typeof itemResolvedSchema>;

// Enum schema and type for the fix availability of vulnerabilities
export const itemFixSchema = z.enum(['Fix available', 'Fix unavailable']);
export type ItemFix = z.infer<typeof itemFixSchema>;

// Enum schema and type for the possible values of the issue categories.
export const issueCategorySchema = z.enum([
  'Build System',
  'Deprecation',
  'Missing Data',
  'Infrastructure',
  'Other',
]);
export type IssueCategory = z.infer<typeof issueCategorySchema>;

// Enum schema and type for the possible package ID types.
export const packageIdTypeSchema = z.enum(['PURL', 'ORT_ID']);
export type PackageIdType = z.infer<typeof packageIdTypeSchema>;

// Search parameter validation schemas

export const paginationSearchParameterSchema = z.object({
  page: z.number().optional(),
  pageSize: z.number().optional(),
});

export const orgPaginationSearchParameterSchema = z.object({
  orgPage: z.number().optional(),
  orgPageSize: z.number().optional(),
});

export const productPaginationSearchParameterSchema = z.object({
  productPage: z.number().optional(),
  productPageSize: z.number().optional(),
});

export const packagePaginationSearchParameterSchema = z.object({
  packagePage: z.number().optional(),
  packagePageSize: z.number().optional(),
});

export const findingsPaginationSearchParameterSchema = z.object({
  findingsPage: z.number().optional(),
  findingsPageSize: z.number().optional(),
});

// sortBy needs to be of form "columnId.asc" or "columnId.desc"
export const sortingSearchParameterSchema = z.object({
  sortBy: z
    .array(
      z.object({
        id: z.string(),
        desc: z.boolean(),
      })
    )
    .optional(),
});

export const adminUserSortFieldSchema = z.enum([
  'username',
  'firstName',
  'lastName',
  'email',
]);

export const adminUsersSearchParameterSchema = z.object({
  ...paginationSearchParameterSchema.shape,
  search: z.string().trim().optional(),
  sortBy: z
    .array(
      z.object({
        id: adminUserSortFieldSchema,
        desc: z.boolean(),
      })
    )
    .optional(),
});

export type AdminUsersSearchParameters = z.infer<
  typeof adminUsersSearchParameterSchema
>;

export const adminProvenanceFileSortFieldSchema = z.enum([
  'url',
  'sizeInBytes',
  'lastModified',
]);

export const adminProvenanceFilesSearchParameterSchema = z.object({
  ...paginationSearchParameterSchema.shape,
  filter: z.string().trim().optional(),
  sortBy: z
    .array(
      z.object({
        id: adminProvenanceFileSortFieldSchema,
        desc: z.boolean(),
      })
    )
    .optional(),
});

export type AdminProvenanceFilesSearchParameters = z.infer<
  typeof adminProvenanceFilesSearchParameterSchema
>;

export const packageSortingSearchParameterSchema = z.object({
  packageSortBy: z
    .array(
      z.object({
        id: z.string(),
        desc: z.boolean(),
      })
    )
    .optional(),
});

export const statusSearchParameterSchema = z.object({
  status: z.array(zOrtRunStatus).optional(),
});

export const severitySearchParameterSchema = z.object({
  severity: z.array(zSeverity).optional(),
});

export const itemStatusSearchParameterSchema = z.object({
  itemResolved: z.array(itemResolvedSchema).optional(),
});

export const itemFixSearchParameterSchema = z.object({
  itemFix: z.array(itemFixSchema).optional(),
});

export const packageIdentifierSearchParameterSchema = z.object({
  pkgId: z.string().optional(),
  pkgIdType: packageIdTypeSchema.optional(),
});

export const packageIdSearchParameterSchema = z.object({
  packageId: z.string().optional(),
});

// Links that name one package set this to find it by an exact match of its identifier.
export const packageIdMatchTypeSearchParameterSchema = z.object({
  pkgIdMatchType: z.literal('exact').optional(),
});

export const projectIdentifierSearchParameterSchema = z.object({
  projectId: z.string().optional(),
});

// Links that name one project set this to find it by an exact match of its identifier.
export const projectIdMatchTypeSearchParameterSchema = z.object({
  projectIdMatchType: z.literal('exact').optional(),
});

export const definitionFilePathSearchParameterSchema = z.object({
  definitionFilePath: z.string().optional(),
});

// Refine validates that the license texts are unique.
export const declaredLicenseSearchParameterSchema = z.object({
  declaredLicense: z
    .array(z.string())
    .refine((items) => new Set(items).size === items.length)
    .optional(),
});

export const isDirectDependencySearchParameterSchema = z.object({
  isDirectDependency: z.enum(['true', 'false']).optional(),
});

export const excludedSearchParameterSchema = z.object({
  excluded: z.enum(['true', 'false']).optional(),
});

// Refine validates that the license texts are unique.
export const detectedLicenseSearchParameterSchema = z.object({
  detectedLicense: z
    .array(z.string())
    .refine((items) => new Set(items).size === items.length)
    .optional(),
});

export const ruleSearchParameterSchema = z.object({
  rule: z
    .array(z.string())
    .refine((items) => new Set(items).size === items.length)
    .optional(),
});

export const vulnerabilityRatingSearchParameterSchema = z.object({
  rating: z.array(zVulnerabilityRating).optional(),
});

// Refine validates that the advisor names are unique.
export const advisorSearchParameterSchema = z.object({
  advisor: z
    .array(z.string())
    .refine((items) => new Set(items).size === items.length)
    .optional(),
});

export const externalIdSearchParameterSchema = z.object({
  externalId: z.string().optional(),
});

// This schema is used to validate the search parameter for the items marked for inspection
// so the link can be shared.
export const markedSearchParameterSchema = z.object({
  marked: z.string().optional(),
});

export const packageMarkedSearchParameterSchema = z.object({
  packageMarked: z.string().optional(),
});

const licenseTablePageSchema = z
  .number()
  .int()
  .positive()
  .optional()
  .catch(undefined);

export const licenseFindingsTableStateSchema = z.object({
  page: licenseTablePageSchema,
  pageSize: licenseTablePageSchema,
});

// Validate entries separately so a malformed table does not discard its siblings.
// Object.fromEntries also preserves arbitrary own keys such as "__proto__" safely.
const licenseTableRecordSchema = <T extends z.ZodType>(entrySchema: T) =>
  z.unknown().transform((value): Record<string, z.output<T>> | undefined => {
    if (!value || typeof value !== 'object' || Array.isArray(value))
      return undefined;

    const entries = Object.entries(value).flatMap(([key, entry]) => {
      const result = entrySchema.safeParse(entry);
      return result.success ? [[key, result.data] as const] : [];
    });
    return entries.length ? Object.fromEntries(entries) : undefined;
  });

export const licensePackagesTableStateSchema =
  licenseFindingsTableStateSchema.extend({
    packageId: z.string().optional().catch(undefined),
    packageIdType: packageIdTypeSchema.optional().catch(undefined),
    packageMarked: z.string().optional().catch(undefined),
    sortBy: z
      .array(
        z.object({
          id: z.enum(['identifier', 'purl']),
          desc: z.boolean(),
        })
      )
      .optional()
      .catch(undefined),
    packages: licenseTableRecordSchema(
      licenseFindingsTableStateSchema
    ).optional(),
    // Compatibility-only defaults, consumed by the first package opened in this license.
    legacyFindings: licenseFindingsTableStateSchema.optional().catch(undefined),
  });

export const licenseTablesSearchParameterSchema = z.object({
  licenseTables: licenseTableRecordSchema(
    licensePackagesTableStateSchema
  ).optional(),
});

export const licenseFindingsSearchParameterSchema = z.object({
  ...paginationSearchParameterSchema.shape,
  ...sortingSearchParameterSchema.shape,
  ...detectedLicenseSearchParameterSchema.shape,
  ...packagePaginationSearchParameterSchema.shape,
  ...findingsPaginationSearchParameterSchema.shape,
  ...packageSortingSearchParameterSchema.shape,
  ...packageIdSearchParameterSchema.shape,
  ...markedSearchParameterSchema.shape,
  ...packageMarkedSearchParameterSchema.shape,
  ...licenseTablesSearchParameterSchema.shape,
});

export type LicenseFindingsTableState = z.infer<
  typeof licenseFindingsTableStateSchema
>;
export type LicensePackagesTableState = z.infer<
  typeof licensePackagesTableStateSchema
>;
export type LicenseFindingsSearchParameters = z.infer<
  typeof licenseFindingsSearchParameterSchema
>;

// This schema is used to validate the filter parameter when filtering
// organizations, products, or repositories with regexp.
export const filterByNameSearchParameterSchema = z.object({
  filter: z.string().optional(),
});

// Job name schema derived from the auto-generated zJobs keys, used as a
// search parameter to control which job section is initially expanded on
// the config page.
export const jobSearchParameterSchema = z.object({
  job: zJobs.keyof().optional(),
});

// Sort fields supported by the dependency graph endpoint.
export const dependencyGraphSortFieldSchema = z.enum(['name', 'packageCount']);
export type DependencyGraphSortField = z.infer<
  typeof dependencyGraphSortFieldSchema
>;

export const dependencyGraphSortSearchParameterSchema = z.object({
  sortBy: z
    .array(
      z.object({
        id: dependencyGraphSortFieldSchema,
        desc: z.boolean(),
      })
    )
    .optional(),
});
