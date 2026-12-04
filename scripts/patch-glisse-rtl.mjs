import fs from 'node:fs';
import path from 'node:path';

const MARKER = '/* NOVA_GLISSE_RTL_PATCHED_V1 */';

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
    console.log(`[patch-glisse-rtl] Already patched: ${path.basename(filePath)}`);
    return;
  }

  const measureTarget =
    'const style = getComputedStyle(bar);\n\t\tpadding = parseFloat(style.paddingLeft) || 0;';
  const measureReplacement =
    `${MARKER}\n\t\tconst style = getComputedStyle(bar);\n\t\tconst isRTL = style.direction === "rtl";\n\t\tbar.__lgRTL = isRTL;\n\t\tpadding = parseFloat(isRTL ? style.paddingRight : style.paddingLeft) || 0;`;

  if (!src.includes(measureTarget)) {
    throw new Error(`Patch marker 1 (measure) missing in ${filePath}`);
  }
  src = src.replace(measureTarget, measureReplacement);

  const paintTarget =
    'const transform = `translateX(${x}px) scale(${sx}, ${sy})`;';
  const paintReplacement =
    'const isRTL = !!bar.__lgRTL;\n\t\tconst dx = isRTL ? -x : x;\n\t\tconst transform = `translateX(${dx}px) scale(${sx}, ${sy})`;';

  if (!src.includes(paintTarget)) {
    throw new Error(`Patch marker 2 (paint transform) missing in ${filePath}`);
  }
  src = src.replace(paintTarget, paintReplacement);

  const rowTarget =
    'row.style.transform = `scale(${1 / sx}, ${1 / sy}) translate(${-x + (sx - 1) * (inset + width / 2)}px, ${(sy - 1) * (inset + height / 2)}px)`;';
  const rowReplacement =
    'row.style.transform = `scale(${1 / sx}, ${1 / sy}) translate(${-dx + (sx - 1) * (isRTL ? -(inset + width / 2) : (inset + width / 2))}px, ${(sy - 1) * (inset + height / 2)}px)`;';

  if (!src.includes(rowTarget)) {
    throw new Error(`Patch marker 3 (row transform) missing in ${filePath}`);
  }
  src = src.replace(rowTarget, rowReplacement);

  const posTarget =
    'const position = (event) => clamp$1(gesture.anchor + (event.clientX - gesture.x) / gesture.scale, 0, slot * (tabs.length - 1));';
  const posReplacement =
    'const position = (event) => {\n\t\tconst delta = (event.clientX - gesture.x) / gesture.scale;\n\t\treturn clamp$1(gesture.anchor + (bar.__lgRTL ? -delta : delta), 0, slot * (tabs.length - 1));\n\t};';

  if (!src.includes(posTarget)) {
    throw new Error(`Patch marker 4 (position) missing in ${filePath}`);
  }
  src = src.replace(posTarget, posReplacement);

  const lightTarget =
    'const x = (event.clientX - box.left) / scale;\n\t\tglass.style.setProperty("--lg-x", `${clamp$1(x / (box.width / scale) * 100, 0, 100)}%`);\n\t\tlens.style.setProperty("--lg-x", `${clamp$1((x - padding - inset - state.x) / width * 100, 0, 100)}%`);';
  const lightReplacement =
    'const x = (event.clientX - box.left) / scale;\n\t\tconst fromStart = bar.__lgRTL ? box.width / scale - x : x;\n\t\tglass.style.setProperty("--lg-x", `${clamp$1(x / (box.width / scale) * 100, 0, 100)}%`);\n\t\tlens.style.setProperty("--lg-x", `${clamp$1((fromStart - padding - inset - state.x) / width * 100, 0, 100)}%`);';

  if (!src.includes(lightTarget)) {
    throw new Error(`Patch marker 5 (light) missing in ${filePath}`);
  }
  src = src.replace(lightTarget, lightReplacement);

  const keyTarget =
    'const index = event.key === "Home" ? 0 : event.key === "End" ? tabs.length - 1 : (current + (event.key === "ArrowRight" ? 1 : tabs.length - 1)) % tabs.length;';
  const keyReplacement =
    'const step = event.key === "ArrowRight" ? (bar.__lgRTL ? tabs.length - 1 : 1) : (bar.__lgRTL ? 1 : tabs.length - 1);\n\t\tconst index = event.key === "Home" ? 0 : event.key === "End" ? tabs.length - 1 : (current + step) % tabs.length;';

  if (!src.includes(keyTarget)) {
    throw new Error(`Patch marker 6 (onKeyDown) missing in ${filePath}`);
  }
  src = src.replace(keyTarget, keyReplacement);

  fs.writeFileSync(filePath, src, 'utf8');
  console.log(`[patch-glisse-rtl] Patched successfully: ${path.basename(filePath)}`);
}

for (const file of targets) {
  patchBundle(file);
}
