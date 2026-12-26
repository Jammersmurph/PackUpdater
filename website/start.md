# Getting started

PackUpdater keeps a NeoForge instance in sync with a hosted Packwiz pack. The same jar works across [supported Minecraft versions](Compatibility). You don't need to edit JVM arguments.

## Playing an existing pack

If the pack already includes PackUpdater, launch it normally. Choose any optional mods when prompted. The updater closes automatically when it finishes.

Installing manually? Only use a pack source you trust. An update can install executable mods.

1. [Download packupdater.jar](https://github.com/Jammersmurph/PackUpdater/releases/latest/download/packupdater.jar) and put it in the instance’s `mods/` directory. Remove older copies.
2. Save [packupdater.properties](https://github.com/Jammersmurph/PackUpdater/releases/latest/download/packupdater.properties) in `config/`. If you already have one, edit that copy.
3. Set `packupdater.url` to the direct `pack.toml` URL supplied by the pack author, then launch Minecraft.

```properties
packupdater.url=https://example.org/my-pack/pack.toml
```

The example URL is a placeholder. Opening your URL in a browser should show plain text beginning with pack metadata, not a repository page.

## Publishing a Packwiz pack

Start with an existing [Packwiz project](https://packwiz.infra.link/tutorials/creating/getting-started/). Back up the project before making changes.

1. Save [packupdater.pw.toml](https://github.com/Jammersmurph/PackUpdater/releases/latest/download/packupdater.pw.toml) in `mods/` in the **source pack**. Packwiz uses this file to download the jar.
2. Add the [configuration file](https://github.com/Jammersmurph/PackUpdater/releases/latest/download/packupdater.properties) to `config/`. Set `packupdater.url` to your [hosted pack URL](Configuration#hosting-the-pack-on-github).
3. From the pack root, refresh the index:

```sh
packwiz refresh
```

Publish the updated pack, including its index and referenced files. Test a fresh instance before distributing it. Players need an initial installation that includes the jar and configuration.

## Running a dedicated server

Install the jar and configuration in the server directory. Add the following line to the server’s configuration only:

```properties
packupdater.server-side=true
```

The updater runs without a window and selects the server side. Review [restricted platforms](Restricted-platforms) for headless launch behavior.

## Next steps

- [Organize optional mods](Optional-mod-groups) into groups players can choose from.
- [Customize the installer](Installer-and-branding) with your pack’s name and artwork.
- [Troubleshoot downloads or repair files](Troubleshooting-and-recovery) if an update stops.
