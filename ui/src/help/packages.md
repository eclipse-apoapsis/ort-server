# Packages

A package is a dependency that the [analyzer](runs.md#analyzer) found in the projects of a
repository, such as a Maven artifact or an npm package. The **Packages** page lists every package
of the run once, even if several projects depend on it, together with the metadata that the
package manager provides: its licenses, its source code, its authors and more.

Expand a package to see its details. The badges under a package mean:

- **CURATED**: [curations](packages.md#curations) have corrected the metadata of the package.
- **EXCLUDED**: only excluded projects or scopes depend on the package. See
  [Excluded Packages](packages.md#excluded-packages).
- **METADATA ONLY**: the package has no source code of its own, for example a Maven BOM that only
  lists other packages. It is not scanned.
- **MODIFIED**: the package was changed compared to the original package, for example in a fork
  of an open source project.

To find out which runs of other repositories contain a package, use
[Search Package](packages.md#search).

## Package ID {#package-id}

The name that identifies the package. It can be shown in two ways, which you choose under
**Package ID type** in your user settings:

- **ORT ID**: the identifier that ORT uses, made of the type, namespace, name and version of the
  package, separated by colons, such as `Maven:org.apache.commons:commons-text:1.10.0`.
- **PURL**: the [package URL](https://github.com/package-url/purl-spec), a standard identifier
  that other tools understand as well, such as `pkg:maven/org.apache.commons/commons-text@1.10.0`.

The expanded package shows the other one of the two.

## Dependency Type {#dependency-type}

Filters the packages by how the projects of the repository use them:

- **Direct**: at least one project depends on the package itself, as listed in its definition
  file, such as `package.json` or `pom.xml`.
- **Transitive**: no project depends on the package directly; it is only a dependency of another
  package.

## Source Artifact {#source-artifact}

The archive with the source code of the package, as published in its package registry, and the
hash value to verify the download. The [scanner](runs.md#scanner) scans either this archive or the
repository of the package, depending on how this ORT Server instance is configured.

## Binary Artifact {#binary-artifact}

The archive that the package manager downloads when the package is used, such as a JAR file or an
npm tarball, and the hash value to verify the download. It usually contains compiled code and is
not scanned.

## Repository {#repository}

The version control repository with the source code of the package: its URL, the revision that
belongs to this version of the package and, if the package is only one part of the repository,
the path of that part. The package manager provides these details, and ORT corrects common
mistakes in them, such as a URL that points to a web page instead of the repository.

## Shortest Dependency Paths {#shortest-dependency-paths}

How the projects of the repository depend on the package. For each project and scope that uses the
package, the path shows the shortest chain of dependencies from the project to the package. A
scope groups the dependencies of a project by their purpose, such as `compile` or `test` in Maven,
or `dependencies` or `devDependencies` in npm.

Select a project or a package on a path to go to it. If the path leads directly from the project
to the package, the package is a direct dependency of the project.

## Curations {#curations}

Corrections to the metadata of the package, for example a missing or wrong declared license, a
wrong repository URL or a missing source artifact. The metadata on this page already includes
them. Curations come from providers that this ORT Server instance is configured with, such as
ClearlyDefined or a repository of curations that your organization maintains, and from the
`.ort.yml` file of the repository. The badge names the provider of each curation.

If several curations change the same value, the one listed first takes precedence.

## Excluded Packages {#excluded-packages}

The list also contains the packages that only excluded projects or scopes depend on, such as the
dependencies of tests, if you have excluded them with
[includes and excludes](runs.md#includes-excludes) or in the `.ort.yml` file. Rules usually
ignore them, and the reports list them separately. If the analyzer is configured to skip excluded
projects and scopes, their packages are not listed at all.

Excluded packages have the **EXCLUDED** badge. Use the **Excluded** filter to show only excluded
packages or to hide them.

## Search Package {#search}

Finds the runs of the repositories in this organization, product or repository that contain a
package. Enter a regular expression that matches the [package ID](packages.md#package-id) in the
format chosen in your user settings, such as `commons-text` or `^pkg:npm/lodash@4\.`. A search for
a PURL takes curations of the PURL into account.

The result lists each matching package with the run that contains it. Select the package to open
it on the **Packages** page of that run.
