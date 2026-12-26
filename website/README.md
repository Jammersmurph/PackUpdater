# PackUpdater website

The [site](https://jammersmurph.github.io/PackUpdater/) is static HTML. The
build renders `start.md`, the repository changelog and the current wiki
guides. Edit those guides on GitHub. To include a new guide, add its wiki
filename and title to `pages` in `build.mjs`. Only the generated `dist/`
directory goes to Pages. Search runs in the browser.

`assets/packupdater.png` is a transparent version of the official logo from the
[companion installer](https://github.com/Jammersmurph/packwiz-installer), with
the light background and outer border removed.
Replace this one file to update the header, homepage, footer and favicon.

## Preview

Use Node.js 24 or later. From `website/`:

```sh
git clone --depth 1 https://github.com/Jammersmurph/PackUpdater.wiki.git wiki
npm ci --ignore-scripts
npm run build
python -m http.server 8000 --bind 127.0.0.1 --directory dist
```

Open `http://127.0.0.1:8000/`. For subsequent builds, use `git -C wiki pull --ff-only`
to refresh the wiki. Local builds use the version from `gradle.properties`;
set `RELEASE_TAG` to override it.

## Publish

The Pages workflow rebuilds after wiki edits and successful `main` push builds.
Use **Actions → Publish website → Run workflow** to refresh it manually, for
example after a manual tag release. The published version label comes from
the latest stable GitHub release. Download links always use `releases/latest`.
