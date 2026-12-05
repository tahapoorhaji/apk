import fs from 'node:fs';
import path from 'node:path';

const MARKER = '/* NOVA_GLISSE_SWITCH_RTL_V3 */';

const targets = [
  path.resolve('node_modules/glisse/dist/index.js'),
  path.resolve('node_modules/glisse/dist/index.cjs'),
];

function patchBundle(filePath) {
  if (!fs.existsSync(filePath)) {
    throw new Error(`Glisse bundle not found: ${filePath}`);
  }
  let src = fs.readFileSync(filePath, 'utf8');
  if (src.includes(MARKER)) {
    console.log(`[patch-glisse-rtl] Already v3-patched: ${path.basename(filePath)}`);
    return;
  }

  // 1. Switch paint(): negate x in RTL so thumb travels leftward from right edge
  const paintTarget = 'thumb.style.transform = `translate(${x}px, -50%) scale(${scale})`;';
  const paintReplacement = `${MARKER}\n\t\t\tconst isSwitchRTL = getComputedStyle(el).direction === "rtl";\n\t\t\tthumb.style.transform = \`translate(\${isSwitchRTL ? -x : x}px, -50%) scale(\${scale})\`;`;

  if (!src.includes(paintTarget)) {
    throw new Error(`Switch paint marker missing in ${filePath}`);
  }
  src = src.replace(paintTarget, paintReplacement);

  // 2. Switch move(): flip drag delta in RTL so dragging left -> ON, dragging right -> OFF
  const moveTarget = 'const dx = (event.clientX - gesture.x) / gesture.scale;';
  const moveReplacement = 'const dirSign = getComputedStyle(el).direction === "rtl" ? -1 : 1;\n\t\t\tconst dx = ((event.clientX - gesture.x) / gesture.scale) * dirSign;';

  if (!src.includes(moveTarget)) {
    throw new Error(`Switch move marker missing in ${filePath}`);
  }
  src = src.replace(moveTarget, moveReplacement);

  // 3. Switch up(): flip release delta in RTL
  const upTarget = 'const value = from + (event.clientX - x) / scale / latest.current.travel;';
  const upReplacement = 'const dirSign = getComputedStyle(el).direction === "rtl" ? -1 : 1;\n\t\t\tconst value = from + ((event.clientX - x) / scale) * dirSign / latest.current.travel;';

  if (!src.includes(upTarget)) {
    throw new Error(`Switch up marker missing in ${filePath}`);
  }
  src = src.replace(upTarget, upReplacement);

  fs.writeFileSync(filePath, src, 'utf8');
  console.log(`[patch-glisse-rtl] v3-patched successfully: ${path.basename(filePath)}`);
}

for (const file of targets) {
  patchBundle(file);
}
