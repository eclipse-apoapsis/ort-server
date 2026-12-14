# License Findings

A run collects licenses from two sources. The **declared license** is the license that the
metadata of a project or package states, such as the `license` field of a `package.json` file. The
**detected licenses** are the licenses that the scanner finds in the source code, for example in
license headers or `LICENSE` files. The two often differ: a package can declare one license while
some of its files are under another. ORT combines them into the
[effective license](license-findings.md#effective-license).

The **Detected Licenses** page lists every license that the scanner found in the projects and
packages of the run, with the number of packages it was found in. Expand a license to see these
packages, and expand a package to see its license findings: the files and lines where the license
was found. The page is empty if the run did not include the
[scanner](runs.md#scanner).

The page shows the findings as the scanner reported them. Corrections such as license finding
curations and path excludes are applied later, when the run is checked against the rules and when
the reports are created.

## Declared License {#declared-license}

The license that the metadata of the project or package states, after ORT has converted it into an
[SPDX expression](license-findings.md#spdx-expression). If the metadata states more than one license, they are
combined with `AND`. Licenses that ORT could not convert are listed after the expression; see
[Unmapped Licenses](license-findings.md#unmapped-licenses).

A package curation can correct the declared license, for example if the metadata is wrong or
missing. The declared license shown here already includes such corrections.

## Detected License {#detected-license}

A license that the scanner found in the source code of the project or package. Select a detected
license to open it on the **Detected Licenses** page, which lists the files that contain it.

## Concluded License {#concluded-license}

The license that a reviewer has decided on for a package, set with a
[package curation](packages.md#curations). It overrides the declared and detected licenses when
ORT determines the [effective license](license-findings.md#effective-license). Most packages have
no concluded license, and projects never have one.

## Effective License {#effective-license}

The license that ORT determined for the project or package from all available information:

1. If the package has a [concluded license](license-findings.md#concluded-license), ORT uses it.
2. Otherwise, ORT combines the declared and detected licenses with `AND`.
3. Where the result offers alternatives with `OR`, ORT applies the configured
   [license choices](license-findings.md#license-choices).

For the detected licenses, ORT takes license finding curations into account and ignores findings in
excluded paths. The effective license can therefore contain other licenses than the ones listed as
detected.

**Not determined** means that the license offers too many alternatives for ORT to apply the license
choices. **None** means that there is no license information at all.

The effective license is available for runs in which the evaluator or the reporter ran. Other runs
show the declared license instead.

## License Choices {#license-choices}

The license choices that ORT applied to determine the
[effective license](license-findings.md#effective-license), in the order it applied them. A license
choice selects one alternative where a license offers several with `OR`.

Each entry shows the selected license, preceded by the part of the license that the choice was made
for if it does not cover the whole license, and where the choice is configured:

- **for this item**: the choice applies only to this package.
- **for the repository**: the choice applies to all projects and packages of the repository.

License choices are configured in the `.ort.yml` file of the repository.

## Processed Declared License {#processed-declared-license}

The result of converting the declared licenses from the metadata into SPDX. It consists of the
resulting [SPDX expression](license-findings.md#spdx-expression), the [mapped licenses](license-findings.md#mapped-licenses) and the
[unmapped licenses](license-findings.md#unmapped-licenses).

## SPDX Expression {#spdx-expression}

A license, or a combination of licenses, written as defined by the
[SPDX specification](https://spdx.github.io/spdx-spec/v2.3/SPDX-license-expressions/):

- A single license is written with its SPDX identifier, such as `Apache-2.0` or `MIT`.
- `AND` means that all of the licenses apply, for example because different files are under
  different licenses.
- `OR` means that you can choose one of the licenses.
- `WITH` adds an exception to a license, such as `GPL-2.0-only WITH Classpath-exception-2.0`.
- An identifier that starts with `LicenseRef-` refers to a license that has no SPDX identifier.
  The scanner uses such identifiers for licenses that it knows, but that are not on the SPDX
  license list.

## Mapped Licenses {#mapped-licenses}

The declared licenses that were not valid SPDX expressions, each with the SPDX expression that ORT
converted it into. For example, `Apache License, Version 2.0` becomes `Apache-2.0`.

## Unmapped Licenses {#unmapped-licenses}

The declared licenses that ORT could not convert into an SPDX expression, for example because the
metadata contains a URL or a free-form text instead of a license name. They are not part of the
SPDX expression, so check them by hand. A package curation can map them to an SPDX expression for
future runs.

## Path {#path}

The file in which the scanner found the license, relative to the root directory of the source code
of the project or package.

Next to the path:

- The copy button copies a license finding curation for this finding to the clipboard. Paste it
  into a package configuration, then fill in the reason, the comment and the concluded license to
  correct a wrong finding in future runs.
- The Software Heritage logo opens the file at the lines of the finding in the
  [Software Heritage](https://www.softwareheritage.org) archive, which keeps copies of public
  source code. It is shown for packages from GitHub, npm, PyPI and Maven. If the archive has no
  copy of this version, the link leads to an error page.

## Lines {#lines}

The lines of the file in which the scanner found the license. `UNKNOWN` means that the scanner did
not report the lines.

## Score {#score}

How closely the text in the file matches the text that the scanner knows for the license, from 0
to 100. A low score can mean that the text was modified or only mentions the license, and is worth
checking. A dash means that the scanner does not report a score.

## Scanner {#scanner}

The name and version of the scanner that found the license, such as ScanCode. Results from earlier
scans of the same source code are reused, so the version can be older than that of the scanner
that this ORT Server instance uses now.
