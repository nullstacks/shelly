# Shelly icon construction

Preview 9 follows Rony Kati’s draw-icons method. The selected soft duotone study keeps the rounded shape language of Shelly's controls, with less visual weight than the alternative heavy strokes. The launcher is unchanged. The ten tab vectors in ic_classic_nav_* now use the selected artwork in docs/redesign/nav-preview. The resource names remain stable.

Draw front-facing, geometric 24-unit SVGs. Center at 12,12, with a 20-unit live square, round caps and joins, 3–4 unit corners. Normal stroke 1.85, secondary body at 18% current color. Compact controls through 18 dp use a 2.05 stroke and small-detail simplification. Keep open spaces at least 1.5 units wide, check at 16 dp. Mirror directional navigation in RTL. Use a single enclosing silhouette and one defining interior gesture. Dots are solid. Badges interrupt the bottom right edge, leaving a 2-unit gap. No shadows, texture or perspective in glyphs.

Files use larger 40 and 44 dp artwork. A blue layered folder or folded paper holds an inset category symbol. The badge is centered in the front panel, with a lighter fold above it. Small preview badges omit the outer sheet. The assistant is a front-facing brain with a center line and two folds on each side. New chat is a speech bubble with a plus. Brand marks are separate, never redrawn or stretched. Use the supplied brand path in an optically centered tile. Preserve its silhouette on dark and light surfaces.

Keep SVG sources in icons. The Kotlin catalog is generated offline from paths, with no runtime XML or external icon fonts. Inspect new symbols next to Terminal, Folder and Search at actual size on both appearances.

## Rebuilding

The app builds from checked-in Kotlin and does not need Node. To regenerate the Kotlin catalogs, install svgpath 2.7.3 outside the source tree and run the compiler from the project root.

```sh
npm install --prefix /tmp/shelly-icons svgpath@2.7.3
NODE_PATH=/tmp/shelly-icons/node_modules node tools/build-icons.cjs
```

The compiler reads the 24-unit control sources, keeps separate paths for body, detail and dots, and derives the compact drawings with an adjusted keyboard and chip. File types live in `icons/files/types.txt`. Each line records a kind, a source glyph, the light tint and its extensions. Folder and folded-paper SVGs are generated previews of the Compose shapes. Small file previews use the badge alone. The 40-unit paper uses a fold from (24,2) to (33,11) and a centered 20-unit badge at (20,23). Folder faces begin at y=13. Brand paths are normalized to absolute commands and cubic curves at three-decimal precision before Android parses them. The original marks, source URLs and attribution notices are under `icons/brands`.

The source catalog contains 133 standard drawings, 28 compact variants, 68 marks and 75 file/folder compositions. Some helper drawings serve only one file or control, and aliases reuse the same drawing. No per-frame SVG parsing is needed.
