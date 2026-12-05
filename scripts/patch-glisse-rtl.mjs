import fs from 'node:fs';
import path from 'node:path';

const MARKER = '/* NOVA_GLISSE_RTL_PATCHED_V2 */';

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
    console.log(`[patch-glisse-rtl] Already v2-patched: ${path.basename(filePath)}`);
    return;
  }

  // 1. Rect-exact SegmentedControl & TabBar attach()
  const attachHeaderTarget = 'const mark = () => bar.toggleAttribute("data-away", active < 0 || Math.abs(state.x - active * slot) > .5);';
  const attachHeaderReplacement = `${MARKER}
\tconst rectForTab = (idx) => {
\t\tif (idx < 0 || idx >= tabs.length) return { x: 0, w: width };
\t\tconst barRect = bar.getBoundingClientRect();
\t\tconst tabRect = tabs[idx].getBoundingClientRect();
\t\tif (!barRect.width || !tabRect.width) return { x: idx * slot, w: width };
\t\treturn {
\t\t\tx: (tabRect.left - barRect.left) + inset,
\t\t\tw: Math.max(0, tabRect.width - inset * 2)
\t\t};
\t};
\tconst minTabX = () => Math.min(...tabs.map((_, i) => rectForTab(i).x));
\tconst maxTabX = () => Math.max(...tabs.map((_, i) => rectForTab(i).x));
\tconst nearestTabIndex = (clientX) => {
\t\tlet best = 0;
\t\tlet bestDist = Infinity;
\t\tfor (let i = 0; i < tabs.length; i++) {
\t\t\tconst r = tabs[i].getBoundingClientRect();
\t\t\tif (clientX >= r.left && clientX <= r.right) return i;
\t\t\tconst d = Math.abs((r.left + r.width / 2) - clientX);
\t\t\tif (d < bestDist) { bestDist = d; best = i; }
\t\t}
\t\treturn best;
\t};
\tconst mark = () => bar.toggleAttribute("data-away", active < 0 || Math.abs(state.x - rectForTab(active).x) > .5);`;

  if (!src.includes(attachHeaderTarget)) {
    throw new Error(`Patch marker 1 (mark) missing in ${filePath}`);
  }
  src = src.replace(attachHeaderTarget, attachHeaderReplacement);

  // 2. paint() uses physical x directly and syncs exact width
  const paintTarget = 'const transform = `translateX(${x}px) scale(${sx}, ${sy})`;\n\t\tlens.style.transform = tint.style.transform = transform;\n\t\tif (thumb) thumb.style.transform = transform;';
  const paintReplacement = `const activeRect = rectForTab(active >= 0 ? active : 0);
\t\tconst wPx = activeRect.w > 0 ? activeRect.w : width;
\t\tlens.style.width = tint.style.width = wPx + "px";
\t\tif (thumb) thumb.style.width = wPx + "px";
\t\tconst transform = \`translateX(\${x}px) scale(\${sx}, \${sy})\`;
\t\tlens.style.transform = tint.style.transform = transform;
\t\tif (thumb) thumb.style.transform = transform;`;

  if (!src.includes(paintTarget)) {
    throw new Error(`Patch marker 2 (paint) missing in ${filePath}`);
  }
  src = src.replace(paintTarget, paintReplacement);

  // 3. settle() moves to rectForTab(active).x
  const settleTarget = 'if (show) move(active * slot, false, instant || !shown);';
  const settleReplacement = 'if (show) move(rectForTab(active).x, false, instant || !shown);';
  if (!src.includes(settleTarget)) {
    throw new Error(`Patch marker 3 (settle) missing in ${filePath}`);
  }
  src = src.replace(settleTarget, settleReplacement);

  // 4. position(event) clamps between minTabX() and maxTabX()
  const posTarget = 'const position = (event) => clamp$1(gesture.anchor + (event.clientX - gesture.x) / gesture.scale, 0, slot * (tabs.length - 1));';
  const posReplacement = 'const position = (event) => clamp$1(gesture.anchor + (event.clientX - gesture.x) / gesture.scale, minTabX(), maxTabX());';
  if (!src.includes(posTarget)) {
    throw new Error(`Patch marker 4 (position) missing in ${filePath}`);
  }
  src = src.replace(posTarget, posReplacement);

  // 5. onPointerDown anchor & onPointerEnd hit-testing via DOM rects
  const downAnchorTarget = 'anchor: tabs.indexOf(tab) * slot,';
  const downAnchorReplacement = 'anchor: rectForTab(tabs.indexOf(tab)).x,';
  if (!src.includes(downAnchorTarget)) {
    throw new Error(`Patch marker 5 (onPointerDown anchor) missing in ${filePath}`);
  }
  src = src.replace(downAnchorTarget, downAnchorReplacement);

  const endIdxTarget = 'const index = Math.round(position(event) / slot);';
  const endIdxReplacement = 'const index = nearestTabIndex(event.clientX);';
  if (!src.includes(endIdxTarget)) {
    throw new Error(`Patch marker 6 (onPointerEnd index) missing in ${filePath}`);
  }
  src = src.replace(endIdxTarget, endIdxReplacement);

  // 6. onKeyDown respects RTL visual direction
  const keyTarget = 'const index = event.key === "Home" ? 0 : event.key === "End" ? tabs.length - 1 : (current + (event.key === "ArrowRight" ? 1 : tabs.length - 1)) % tabs.length;';
  const keyReplacement = 'const isRTL = getComputedStyle(bar).direction === "rtl";\n\t\tconst step = event.key === "ArrowRight" ? (isRTL ? tabs.length - 1 : 1) : (isRTL ? 1 : tabs.length - 1);\n\t\tconst index = event.key === "Home" ? 0 : event.key === "End" ? tabs.length - 1 : (current + step) % tabs.length;';
  if (!src.includes(keyTarget)) {
    throw new Error(`Patch marker 7 (onKeyDown) missing in ${filePath}`);
  }
  src = src.replace(keyTarget, keyReplacement);

  // 7. Switch thumb RTL travel sign
  const switchPaintTarget = 'thumb.style.transform = `translate(${x}px, -50%) scale(${scale})`;';
  const switchPaintReplacement = 'const isSwitchRTL = getComputedStyle(el).direction === "rtl";\n\t\t\tthumb.style.transform = `translate(${isSwitchRTL ? -x : x}px, -50%) scale(${scale})`;';
  if (!src.includes(switchPaintTarget)) {
    throw new Error(`Patch marker 8 (Switch paint) missing in ${filePath}`);
  }
  src = src.replace(switchPaintTarget, switchPaintReplacement);

  fs.writeFileSync(filePath, src, 'utf8');
  console.log(`[patch-glisse-rtl] v2-patched successfully: ${path.basename(filePath)}`);
}

for (const file of targets) {
  patchBundle(file);
}
