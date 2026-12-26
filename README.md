<div align="center">

[![YouTube video](https://img.youtube.com/vi/K5IWLnmVp1Y/maxresdefault.jpg)](https://www.youtube.com/watch?v=K5IWLnmVp1Y&t=796)  

# PackUpdater

**A single-jar NeoForge modpack updater that runs before Minecraft starts.**

Configured through a file in the instance, so players never need JVM arguments.

![GitHub Release](https://img.shields.io/github/v/release/Jammersmurph/PackUpdater) · [Website](https://jammersmurph.github.io/PackUpdater/) · [Documentation](https://jammersmurph.github.io/PackUpdater/docs/) · [Report an issue](https://github.com/Jammersmurph/PackUpdater/issues) · [PackWiz](https://packwiz.infra.link)

</div>

---

## What it does

Drop the jar in a modpack and it takes care of itself. On every launch, before mods load,
PackUpdater syncs the instance against your pack's `pack.toml`: new mods arrive, changed files are
replaced, and removed files are cleaned up. Downloads are checked against PackWiz's
content hashes before installation. PackUpdater's desktop experience includes:

- A purple-themed progress window that closes automatically after updating.
- Your modpack's name and custom artwork in the updater.
- Searchable optional mods, with collapsible groups and group-wide selection.
- Plain-language download errors with **Try again** and expandable technical details.

These are standard PackUpdater features, delivered through its maintained
[companion installer](https://github.com/Jammersmurph/packwiz-installer).
Replacing the installer remains an advanced configuration option; the Packwiz
tool and existing pack format are unchanged.

See the author guides below or the [release changelog](CHANGELOG.md).

## Minecraft compatibility

PackUpdater is a general NeoForge updater, with loader integrations for both older
ModLauncher-based releases and newer NeoForge. The current source supports
**NeoForge for Minecraft 1.20.1 through 26.3 with one jar** and no JVM arguments.
If you encounter a compatibility problem, [open a GitHub issue](https://github.com/Jammersmurph/PackUpdater/issues/new)
with your Minecraft and NeoForge versions and launch log.

See [Compatibility](https://github.com/Jammersmurph/PackUpdater/wiki/Compatibility)
and [test details](docs/Compatibility.md) for loader integration,
test coverage, and environment limitations. Expanded compatibility is included
in 1.7.0 and later; the 1.6.3 jar does not include it.

## Verify or repair an installation (1.8.0)

If a download fails, start with **Try again**. It rechecks the pack and retries
without applying a partial update. **Show details** is there if you need help.
**Skip update**, when offered, continues without the update. For persistent
problems, see [Troubleshooting and recovery](https://github.com/Jammersmurph/PackUpdater/wiki/Troubleshooting-and-recovery).

Use the updated companion installer with PackUpdater 1.8.0. Older or third-party
installers may ignore the request and run a normal update. The built-in direct
engine also supports these requests.

1. Close Minecraft. Inside the instance's game directory, create `.packupdater`
   if needed, then create a plain text file named `request` inside it (no extension).
2. Write **`verify`** to compare managed files against the currently hosted pack
   without applying the update, or **`repair`** to recheck and apply it. Repair
   may also install a newer pack version. Both require access to the pack.
3. Launch normally. Check `.packupdater/last-update.properties` for proposed
   or applied changes. A completed request removes the `request` file. Delete it
   manually to cancel a queued request before launching.

If an edited file would be replaced or removed, the updater copies it to
`.packupdater/local-<id>/` first. The detailed report lists that directory.
Copy back individual edits as needed. These backups are not automatically
pruned. On migration from 1.7, the direct engine also backs up changed files
when an old hash is unavailable. Keep enough free space for downloads and old
copies. Do not delete `.packupdater/transaction` during recovery.

For support, share `.packupdater/support.properties` (counts and runtime
information only). The detailed report contains relative file names. Neither
file is uploaded automatically. The two engines keep their own installation
manifests; an older installer does not participate in locking or recovery.

## For modpack authors

Two files, nothing else:

**1. `mods/packupdater.pw.toml`** and **2. `config/packupdater.properties`** — both are
attached to the [release assets](https://github.com/Jammersmurph/PackUpdater/releases). Drop each
one in as-is; the only edit you need is the pack URL, which PackUpdater cannot discover on its own:

```properties
packupdater.url=https://raw.githubusercontent.com/you/pack/main/pack.toml
```

> On GitHub the URL must use the `raw.githubusercontent.com` host with the branch in the path. A
> `github.com` blob link returns HTML, and the update fails with a 404 that looks like a missing
> pack. See [Configuration](https://github.com/Jammersmurph/PackUpdater/wiki/Configuration#hosting-the-pack-on-github).

**Optional mods on Android.** Restricted platforms such as Android launchers get no optional mods at
all, because there is no window there to decline them and an optional mod is often desktop-only. A
pack author opts one in, in that mod's own metadata:

```toml
[option]
optional = true
packupdater-allow-restricted = true
```

Desktop is unaffected — the installer's window still appears and the player chooses.

**Dedicated servers.** Set `packupdater.server-side=true` in the server's config. It changes
nothing about how the update runs; it only tells the installer to install server-side mods and to
skip the window, since a server has neither.

Then:

```
packwiz refresh
```

That override is universal: releases publish the jar as a version-less `packupdater.jar` and the
file carries an `[update.github]` block, so one copy keeps working forever and `packwiz update`
handles new releases. **No CI changes needed** — if your pack already runs `packwiz update --all`,
PackUpdater is picked up automatically.

### Optional-mod groups

Download **`optional-groups.toml`** from a release, or copy the
[example](examples/optional-groups.toml), and place it **beside your hosted
`pack.toml`**—not in the client's `config/` folder:

```toml
version = 1

[[groups]]
id = "vr"
name = "VR Support"
description = "Enable these mods when playing with a VR headset."
mods = [
    "mods/vivecraft.pw.toml",
    "mods/vivecraft-compat.pw.toml",
]
```

Replace the paths with your own **optional** mods' `.pw.toml` paths. Players can
expand groups, select entire groups, or change individual mods. Ungrouped optional
mods remain available, and existing selections/defaults are preserved.
No Packwiz tool changes or index entry are needed for this config.

See the [full optional-group guide](https://github.com/Jammersmurph/PackUpdater/wiki/Optional-mod-groups) for all fields,
fallbacks, and examples.

### Pack branding and existing configurations

PackUpdater uses your `pack.toml` name automatically. Add one `icon.png`,
`icon.webp`, `icon.jpg`, `icon.jpeg`, `icon.gif`, or `icon.bmp` beside it for
custom artwork. Multiple matching icons keep the default PackUpdater logo.

**Existing explicit installer URLs are not replaced automatically.** If your
pack still points at the original installer, update its configuration to:

```properties
packupdater.installer-url=https://api.github.com/repos/Jammersmurph/packwiz-installer/releases/latest
```

See [installer source, artwork, and migration](https://github.com/Jammersmurph/PackUpdater/wiki/Installer-and-branding).

## Documentation

**[Browse and search the documentation](https://jammersmurph.github.io/PackUpdater/docs/)** or edit the guides on the [GitHub wiki](https://github.com/Jammersmurph/PackUpdater/wiki).

- [Configuration](https://github.com/Jammersmurph/PackUpdater/wiki/Configuration) — every key, grouped by intent
- [Troubleshooting and recovery](https://github.com/Jammersmurph/PackUpdater/wiki/Troubleshooting-and-recovery) — retry, verify, repair and recover local edits
- [Compatibility](https://github.com/Jammersmurph/PackUpdater/wiki/Compatibility) — supported versions, one-jar installation, and verification
- [Optional-mod groups](https://github.com/Jammersmurph/PackUpdater/wiki/Optional-mod-groups) — group configuration and selection behavior
- [Installer and branding](https://github.com/Jammersmurph/PackUpdater/wiki/Installer-and-branding) — default source, artwork, and migration
- [Restricted platforms](https://github.com/Jammersmurph/PackUpdater/wiki/Restricted-platforms) — Android launchers and headless servers
- [How it works](https://github.com/Jammersmurph/PackUpdater/wiki/How-it-works) — architecture and design notes
- [Building](https://github.com/Jammersmurph/PackUpdater/wiki/Building) — development setup
- [Changelog](CHANGELOG.md) — release details and migration notes (in this repository)

## Publishing releases

For coordinated changes, publish the companion installer first. Set `mod_version`
in `gradle.properties`, add a matching `## <version> — <title>` section to
`CHANGELOG.md`, and push to `main`. After a successful build, CI tags and releases
the new version. Existing releases are skipped. Matching manual tags still work.
If the tagged commit is on `main` and GitHub marks the release as the latest stable
release, CI also uploads `packupdater.jar` to
[Modrinth](https://modrinth.com/mod/packwiz-updater/) using the repository secret
`MODRINTH_TOKEN`. The token must have permission to create versions on that project.
Minecraft compatibility comes from `supported_minecraft_versions` in `gradle.properties`;
the loader is NeoForge, and release notes are copied from GitHub. A Modrinth
upload failure does not fail CI or undo the GitHub release.

## Credits

PackUpdater is a heavily modified fork of **[BrassUpdater](https://github.com/Brassworks-smp/BrassUpdater)** by
**[swzo](https://github.com/salem-5)**, the auto-updater for the Brassworks SMP. That mod is where
the transformation-service approach, the bootstrap-then-installer hand-off, and the loading-screen
progress reporting all come from.

The fork rebranded it to a neutral identity, replaced JVM-argument-only configuration with a config
file, made every URL configurable instead of pinned to a fork, fixed a build that could not
compile, turned the embedded bootstrap from an opaque binary into readable source, and added
install paths that work on platforms that cannot start a second JVM or show a window.

Thanks to swzo for the original work, and to the upstream
[PackWiz](https://github.com/packwiz/packwiz-installer) project. PackUpdater's
maintained companion installer builds on their installation engine.

## License

MIT — see [LICENSE](LICENSE).
