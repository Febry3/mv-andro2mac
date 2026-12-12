import { readdir, readFile } from "node:fs/promises";
import { dirname, extname, join, relative } from "node:path";
import { fileURLToPath } from "node:url";

const root = join(dirname(fileURLToPath(import.meta.url)), "..");
const src = join(root, "src");

const allowed = new Set([".css", ".astro", ".tsx", ".ts"]);
const checks = [
  {
    pattern: /text-transform\s*:\s*uppercase/i,
    label: "text-transform: uppercase",
  },
  {
    pattern: /text-transform\s*:\s*small-caps/i,
    label: "text-transform: small-caps",
  },
  {
    pattern: /textTransform\s*:\s*["']uppercase["']/i,
    label: "textTransform: uppercase",
  },
  {
    pattern: /font-variant\s*:\s*small-caps/i,
    label: "font-variant: small-caps",
  },
  {
    pattern: /\b(linear|radial|conic)-gradient\(/i,
    label: "decorative gradient",
  },
  {
    pattern: /\bstatus-pill\b/i,
    label: "badge pill (status-pill)",
  },
  {
    pattern: /\bnotch-pill\b/i,
    label: "badge pill (notch-pill)",
  },
];

async function walk(directory) {
  const entries = await readdir(directory, { withFileTypes: true });
  const files = [];
  for (const entry of entries) {
    const path = join(directory, entry.name);
    if (entry.isDirectory()) {
      files.push(...(await walk(path)));
    } else if (allowed.has(extname(entry.name))) {
      files.push(path);
    }
  }
  return files;
}

function sanitizeAstro(source) {
  // Documentation may quote the forbidden declaration inside code blocks.
  return source.replace(/<(code|pre)\b[^>]*>[\s\S]*?<\/\1>/gi, (block) =>
    block.replace(/[^\n]/g, " ")
  );
}

const failures = [];
for (const file of await walk(src)) {
  const raw = await readFile(file, "utf8");
  const source = extname(file) === ".astro" ? sanitizeAstro(raw) : raw;
  const lines = source.split("\n");
  lines.forEach((line, index) => {
    for (const check of checks) {
      if (check.pattern.test(line)) {
        failures.push(
          `${relative(root, file)}:${index + 1}  ${check.label}`
        );
      }
    }
  });
}

if (failures.length > 0) {
  console.error("Design rules failed.\n");
  for (const failure of failures) console.error(`  ${failure}`);
  console.error(
    "\nSentence case only; no badge pills; flat fills. Acronyms such as QR, MIT, HEIC and SF keep their letters."
  );
  process.exit(1);
}

console.log("Design rules: OK (sentence case, no badge pills, no gradients).");
