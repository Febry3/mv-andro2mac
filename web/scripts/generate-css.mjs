import { readFile, writeFile, mkdir } from "node:fs/promises";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";

const here = dirname(fileURLToPath(import.meta.url));
const root = join(here, "..");
const tokens = JSON.parse(
  await readFile(join(root, "design", "tokens.json"), "utf8")
);

const lines = [];
lines.push("/* Generated from design/tokens.json. Do not edit by hand. */");

const dark = tokens.color.dark;
const light = tokens.color.light;

function colorBlock(selector, palette) {
  lines.push(`${selector} {`);
  for (const [key, value] of Object.entries(palette)) {
    lines.push(`  --ds-color-${kebab(key)}: ${value};`);
  }
  lines.push(`  --ds-notch-bg: ${tokens.notch.background};`);
  lines.push("}");
}

colorBlock(":root", light);
colorBlock('[data-theme="light"]', light);
colorBlock('[data-theme="dark"]', dark);

lines.push(":root {");
lines.push(`  --ds-font-display: ${tokens.font.display};`);
lines.push(`  --ds-font-text: ${tokens.font.text};`);
lines.push(`  --ds-font-mono: ${tokens.font.mono};`);

for (const [role, value] of Object.entries(tokens.type)) {
  lines.push(`  --ds-type-${role}-size: ${value.size}px;`);
  lines.push(`  --ds-type-${role}-line: ${value.line}px;`);
  lines.push(`  --ds-type-${role}-weight: ${value.weight};`);
  lines.push(`  --ds-type-${role}-tracking: ${value.tracking}px;`);
}

for (const [key, value] of Object.entries(tokens.radius)) {
  lines.push(`  --ds-radius-${kebab(key)}: ${value}px;`);
}

for (const [key, value] of Object.entries(tokens.space)) {
  lines.push(`  --ds-space-${key}: ${value}px;`);
}

for (const [key, value] of Object.entries(tokens.motion)) {
  const name = key.startsWith("ease") || key === "spring" ? key : `motion-${key}`;
  lines.push(`  --ds-${kebab(name)}: ${typeof value === "number" ? `${value}ms` : value};`);
}

lines.push(`  --ds-icon-stroke: ${tokens.icon.stroke};`);
for (const [key, value] of Object.entries(tokens.icon.sizes)) {
  lines.push(`  --ds-icon-size-${key}: ${value}px;`);
}

lines.push(`  --ds-gallery-capacity: ${tokens.gallery.capacity};`);
lines.push(`  --ds-gallery-text-preview-length: ${tokens.gallery.textPreviewLength};`);
lines.push(`  --ds-gallery-thumbnail-pixels: ${tokens.gallery.thumbnailPixels}px;`);

for (const [key, value] of Object.entries(tokens.notch)) {
  if (key === "background") continue;
  lines.push(`  --ds-notch-${kebab(key)}: ${value}px;`);
}
lines.push("}");

function kebab(value) {
  return value.replace(/[A-Z]/g, (letter) => `-${letter.toLowerCase()}`);
}

await mkdir(join(root, "src", "styles"), { recursive: true });
await writeFile(
  join(root, "src", "styles", "tokens.generated.css"),
  lines.join("\n") + "\n"
);
await mkdir(join(root, "public"), { recursive: true });
await writeFile(
  join(root, "public", "tokens.json"),
  JSON.stringify(tokens, null, 2) + "\n"
);
console.log("Wrote src/styles/tokens.generated.css and public/tokens.json");
