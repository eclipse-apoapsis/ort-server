# License Findings

A run collects licenses from two sources. The **declared license** is the license that the
metadata of a project or package states, such as the `license` field of a `package.json` file. The
**detected licenses** are the licenses that the scanner finds in the source code, for example in
license headers or `LICENSE` files. The two often differ: a package can declare one license while
some of its files are under another. ORT combines them into the
[effective license](license-findings.md#effective-license).

The **Detected Licenses** page shows the license and copyright findings of the scanner as ORT
assigns them to the projects and packages of the run. The tabs group the findings by single
license, by license expression, and by package or project, each with the number of findings and
packages. Select a row to see its findings below: the files and lines where the license was found.
The **Copyrights** tab lists the copyright statements. The filters and the selection are part of
the address of the page, so a link to it shows the same findings.

Packages are shown with their ORT identifier or their package URL, as set in the user settings.
Projects have no package URL, so they are always shown with their ORT identifier. Use **Show** to
see only the findings of packages or only those of projects.

ORT applies the configuration of the run to the findings, such as license finding curations, path
excludes, and license choices. The page shows the result once the evaluator has finished, or the
reporter if the run has no evaluator. Until then, and for runs with neither of them, it shows the
findings as detected. The page is empty if the run did not include the
[scanner](runs.md#scanner).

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

The search field above the table narrows it to the entries that contain the text, ignoring case:
licenses and expressions by their name, packages and projects by their ORT identifier, packages also
by their PURL, and copyrights by their statement. The search narrows the table only: select a row to filter the findings by it.

## Presets {#presets}

The presets above the tabs answer common questions about the detected licenses. Each one opens a
tab and sets the filters for its question, and its number counts the entries that tab then shows.
Selecting a preset again removes its filters. A preset removes the search, the selected row, and the
filters of the other presets, as they would narrow its result, but keeps the other filters, such
as the scanner.

- **Not open source** opens **Licenses** with the **Categories** of licenses that are not open
  source. It counts licenses.
- **Copyleft** opens **Licenses** with all **Categories** whose names contain `copyleft`. It counts
  licenses.
- **Not classified** opens **Licenses** with **(uncategorized)** in **Categories**: the licenses that
  the license classifications of the run do not cover yet. It counts licenses.
- **Changed by configuration** opens **Licenses** with **Changed by package configurations** in the
  **Findings** menu: the findings that a license finding curation or a path exclude changed. It
  counts the licenses of these findings.
- **Missing from NOTICE files** opens **Copyrights** with **Missing from NOTICE files** in the
  **Copyrights** menu: the unmatched statements and the copyright garbage. It counts copyright
  statements.

A preset is left out if the run has none of its categories. The presets need the configuration of
the run, so they are disabled until the evaluator or the reporter has finished.

## Status {#finding-status}

What the configuration of the run does to a license finding:

- **Included**: the finding is used as the scanner detected it.
- **Curated**: a license finding curation replaced the detected license. The finding shows the
  license of the curation, and the detected one below it.
- **Excluded**: the file of the finding matches a path exclude, so ORT ignores the finding.
- **Removed**: a license finding curation removed the finding, as the detection was wrong.

By default, only included and curated findings are shown, as these are the ones that ORT uses for
the [effective license](license-findings.md#effective-license). The **Findings** menu offers other
choices: **Changed by package configurations** shows the curated, excluded, and removed findings,
and **Everything the scanner found** shows the findings of all statuses. Single statuses can be
selected in the same menu. Hover over a status to see the curation or the path exclude behind it.
Findings of excluded packages and projects are hidden unless **Include excluded packages and
projects** is on under **More filters**.

## Status {#copyright-status}

How ORT uses a copyright statement that the scanner found:

- **Matched**: the statement is assigned to the license findings close to it in the same file.
- **Unmatched**: no license finding is close enough, so the statement belongs to no license.
- **Garbage**: the statement is configured as copyright garbage, and ORT ignores it.
- **Excluded**: the file of the statement matches a path exclude.

By default, only matched statements are shown. The **Copyrights** menu offers **Missing from NOTICE
files**, which shows the unmatched statements and the copyright garbage, and **All copyrights**.

## Categories {#license-categories}

The categories that the license classifications of the run assign to a license, such as
`permissive` or `copyleft`. Select categories in the **Categories** menu to only show findings with
a license of one of them, or **(uncategorized)** to find licenses that the license classifications
do not cover yet.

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

On the **Detected Licenses** page, the licenses that a license choice did not select are struck
through. ORT rules do not see them. Turn on **Apply license choices** under **More filters** to leave
them out of the counts, and to hide findings that only have such licenses.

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
  source code. If the archive has no copy of the file, the link leads to an error page.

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

On the **Detected Licenses** page, select the scanner of a finding to see its configuration and
the [provenance](license-findings.md#provenance) that was scanned. If the findings of a run are from more than one
scanner, the **Scanner** filter shows only the findings of one of them.

## Provenance {#provenance}

The source code that the scanner scanned for a finding, which is one of:

- A **source artifact**, with its URL and checksum.
- A **repository**, with its URL and the revision that was scanned. If the file is part of a
  sub-repository, such as a Git submodule, this is the sub-repository, and the path of the
  sub-repository in the main repository is shown as well. The [path](license-findings.md#path) of the file starts
  with it.
