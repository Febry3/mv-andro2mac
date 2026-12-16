# Tray Web

The Tray landing page and the living documentation for Tray's visual language,
built with Astro and React. The site has two parts:

- **`/`** — the landing page: what Tray does, how pairing works and where to build it.
- **`/design-system`** — tokens, type, color, icons, the pure-black notch and live
  previews of the four Android screens.

## Run

```sh
npm install
npm run dev      # http://127.0.0.1:4321
npm run build    # static output in dist/
npm run preview  # serve dist/
```

`npm run dev` and `npm run build` regenerate the CSS variables from
`design/tokens.json` first. Edit the JSON, not the generated CSS.

## Pages

Landing:

- `/` — editorial landing page with the notch stage, principles and downloads

Design system:

- `/design-system` — overview, principles and palette
- `/design-system/color` — light and dark palettes, contrast, pure-black rules
- `/design-system/type` — type scale and font stacks
- `/design-system/icons` — Hugeicons Stroke Rounded gallery and usage rules
- `/design-system/space` — radii, spacing, motion and elevation
- `/design-system/components` — buttons, cards, status, list rows, notices
- `/design-system/notch` — notch extension, tabbed Clipboard/Pairing pages, 20-item gallery, anatomy and macOS notes
- `/design-system/interactive-notch` — full-size playground for hovering the extension, switching pages and drag-testing gallery rows
- `/design-system/mobile` — Home, Pairing, Share and Result screens in a phone frame
- `/design-system/tokens` — token tables and generated CSS

Deep links for reviews:

```text
/design-system/notch/?state=collapsed
/design-system/notch/?state=expanded&page=clipboard
/design-system/notch/?state=expanded&page=pairing
/design-system/notch/?state=collapsed&menu=light
/design-system/mobile/?screen=result&phone=dark
/design-system/?theme=light
```

## Structure

```text
design/tokens.json          canonical token values
scripts/generate-css.mjs    tokens.json -> CSS variables + public/tokens.json
src/styles/tokens.generated.css
src/styles/global.css       docs shell and component styles
src/styles/landing.css      landing page styles
src/layouts/LandingLayout.astro
src/layouts/DocsLayout.astro
src/components/react/       interactive demos and controls
src/pages/index.astro       landing page
src/pages/design-system/    documentation pages
```

## Relationship to the apps

The macOS notch extension and 20-item gallery are now implemented in Swift
(`mac/Sources/TrayApp/NotchPanel.swift`). The native layout is the final
**wrap** version: nothing visible at rest, opened by hovering the top-center
notch, then shown as the full wrap with a tabbed body below. This web demo still
shows the earlier below-bar variant and needs a follow-up. Android is not wired
to the design system, and native icon adoption is still pending.

Icons use the free Hugeicons Stroke Rounded set through
`@hugeicons/react` and `@hugeicons/core-free-icons`. The `TrayIcon` wrapper is
the only place that sets size and stroke.

## Rules

- **Sentence case only.** No fully uppercase lettering. That means no
  `text-transform: uppercase`, no small-caps, and no manually typed all-caps
  labels. Use weight and color for hierarchy. Acronyms such as QR, MIT, HEIC and
  SF keep their letters.
- **No badge slop.** Metadata is plain text separated by dots. Status is a dot
  plus a sentence-case label. Do not use tinted pills or capsule badges for
  status and metadata.
- **Flat fills.** No decorative gradients or glows on UI surfaces. Depth comes
  from hairlines and spacing.
- `npm run check` enforces the casing, badge and gradient rules and runs before
  `dev` and `build`. Add new checks to `scripts/check-rules.mjs`.

## Decided

- The notch **extends the Mac's default notch from directly below it**: flush
  against the menu bar bottom, square top corners and rounded bottom. It never
  covers the camera cutout or the menu bar.
- Resting state adds no component; the notch itself is the hover target.
- The clipboard gallery holds at most 20 items, in memory only.

## Open decisions

- Success green: `#30D158` (native) or `#71BA7E` (reference screenshot).
- Android theme: light default, system-following, or manual switch.
- Font delivery on Android: bundled Inter or system fallback.
