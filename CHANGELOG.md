# PackUpdater changelog

## 1.8.1 — recovery when Windows blocks a file

PackUpdater and the companion installer now leave files in place when they
already match the recovery copy. They briefly retry file moves denied by the OS.
If a file still can't be restored, recovery continues with the other files and
keeps the journal and backups for the next attempt. The companion installer
identifies the blocked file and explains how to resume.

**Already stuck on 1.8.0?** Close Minecraft and your launcher. If the updater
can't update itself, replace the old `mods/packupdater.jar` with the jar from
this release before relaunching. Leave `.packupdater/transaction` intact.
See [recovery instructions](https://jammersmurph.github.io/PackUpdater/docs/troubleshooting-and-recovery/#recover-after-an-interruption).

## 1.8.0 — installation reliability

PackUpdater and its updated companion installer stage managed files before
replacing or removing anything. They share an installation lock and a recovery
journal, so a later launch can roll back an interrupted commit.

- Stream downloads to disk and retry transient payload failures.
- Explain update failures in plain language. **Show details** reveals technical
  information, and **Try again** rechecks the pack without installing partial updates.
- Back up detected local edits before replacing or removing them.
- Request a one-time `verify` or `repair` using `.packupdater/request`.
- Inspect the local file list in `.packupdater/last-update.properties` or
  share the path-free summary in `.packupdater/support.properties`.
- The direct engine now checks pack index and metafile hashes, respects
  side restrictions and `preserve`, and retains known files it cannot
  resolve through platform APIs.

Forked installs require the matching companion update for these features.
The companion defers approved MultiMC component edits until the pack succeeds.
See [Troubleshooting and recovery](https://github.com/Jammersmurph/PackUpdater/wiki/Troubleshooting-and-recovery)
for step-by-step instructions. No configuration change is needed for packs
already using the default installer.

## 1.7.0 — wider NeoForge compatibility

One drop-in jar now supports **NeoForge for Minecraft 1.20.1 through 26.3**.

- Keep one drop-in jar and the existing ModLauncher startup path for 1.21.1.
- Support original-namespace NeoForge 1.20.1 in the same jar, using Java 17
  bytecode and both generations of mod metadata. No extra compatibility mod is
  needed or bundled.
- Add an early mod-file locator for newer NeoForge releases without ModLauncher.
  Both integrations call the same updater and are guarded against duplicate runs.
- Verify desktop updating on Minecraft 1.20.1 / NeoForge 47.1.106 (Java 17),
  Minecraft 1.21 / NeoForge 21.0.167,
  1.21.1 / NeoForge 21.1.216, and 26.3 / NeoForge 26.3.0.115.
  These form the desktop regression checks for the broader support range.
- Widen the jar metadata and Modrinth version list to cover NeoForge's stable
  Minecraft releases from 1.20.1 through 26.3. Earlier metadata accepts both loader
  identifiers and language-provider version schemes. Compatibility problems can
  be reported through GitHub issues.
- Replace private-field progress-bar reflection with an updater-owned bar.
  Cosmetic progress failures cannot interrupt updating.
- Add real-loader test suites and a visible, sequential Prism/Packwiz test
  fixture using harmless config files, not a helper mod. The final older-version
  change was regression-tested on 1.21. See [Compatibility](docs/Compatibility.md)
  for coverage and limitations.
- Publish the supported Minecraft version list to Modrinth instead of only the
  build target.
- Automatically tag and publish new versions after successful CI on `main`,
  using `mod_version` from `gradle.properties`; already released versions are skipped.
- Include these compatibility notes in the GitHub release. Modrinth publication
  is best-effort: upload failures do not fail CI or block the GitHub release.

## 1.6.3 — 2026-11-20

This release makes the maintained PackUpdater installer the default and
documents its desktop features as part of the PackUpdater experience. The
installer remains independently updateable and configurable; the capabilities
below do not require changes to the Packwiz tool.

### Default update experience

- Changed the built-in installer endpoint to
  `https://api.github.com/repos/Jammersmurph/packwiz-installer/releases/latest`.
- Updated the bundled and release-attached `packupdater.properties` to use that
  same default. New configurations do not need an installer URL change to get
  the supported PackUpdater interface.
- Standard desktop features now documented together:
  - Purple theme and square PackUpdater branding.
  - Pack name from `pack.toml` in the header and window title.
  - Optional pack artwork in both the header and window icon.
  - Searchable optional-mod selection, including collapsible groups.
  - Expandable activity log and failed-download details.
  - Automatic closing after successful updating, rather than a new completion
    prompt. Original optional-mod reminders and error prompts remain.

### Optional-mod groups

- Added a release-attached and JAR-packaged **`optional-groups.toml`** example.
- Added a full guide for defining VR, visual, or other groups using optional
  `.pw.toml` metadata paths.
- Documented whole-group enable/disable, individual overrides, mixed-state
  indicators, enabled counts, search, ungrouped choices, and Save/Cancel.
- Grouping preserves existing choices and defaults. Required mods cannot be
  made optional by listing them in a group; side restrictions still apply.
- Missing configuration keeps the normal list. Invalid configuration warns and
  falls back safely. Duplicate membership uses the first group.

### Pack artwork

- Documented PNG, WebP, JPG/JPEG, GIF (first frame), and BMP support, including
  files whose actual image format does not match the extension.
- Documented the exactly-one-icon rule: multiple supported `icon.*` candidates
  beside `pack.toml` keep the default logo.
- Documented aspect-ratio preservation, the 1 MiB/2048×2048 limits, and the
  shared three-second remote lookup deadline.

### Documentation and distribution

- Added an authoring example, optional-group reference, and
  installer/branding/migration guide.
- Updated first-run config comments to describe automatic completion and group
  placement, and corrected the claim that a blank installer URL disables updates.
- Releases retain the version-less `packupdater.jar` asset and now publish:
  `packupdater.jar`, `packupdater.pw.toml`, `packupdater.properties`, and
  `optional-groups.toml`.
- Added regression coverage for default URL consistency, packaged examples,
  omitted/blank settings, and preservation of existing explicit installer URLs.
  All 45 PackUpdater tests passed.

### Migration and compatibility

- **Existing configuration files are not overwritten.** A pack explicitly using
  the original upstream URL keeps it until its author changes the setting in
  the pack repository.
- JVM overrides remain higher priority than file settings.
- A missing or blank installer URL uses the new default; it does not disable
  self-update checks.
- `packupdater.dev` still selects the modpack's development URL, not a separate
  installer development release.
- Android, dedicated-server, and silent-fallback behavior is unchanged.
  Grouping does not opt desktop-only mods into restricted platforms.

See the [migration guide](https://github.com/Jammersmurph/PackUpdater/wiki/Installer-and-branding#migrating-an-existing-pack) and
[optional-group guide](https://github.com/Jammersmurph/PackUpdater/wiki/Optional-mod-groups).
