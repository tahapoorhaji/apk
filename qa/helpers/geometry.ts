import type { Page } from '@playwright/test';

export interface GeometryAuditResult {
  overflowX: number;
  clippedButtons: string[];
  offscreenInputs: string[];
  zeroSizedControls: string[];
  parentOverflowErrors: string[];
  verticalTextClips: string[];
  segmentedParityErrors: string[];
  rowOverlapErrors: string[];
  menuOverflowErrors: string[];
}

export async function auditViewportGeometry(page: Page): Promise<GeometryAuditResult> {
  return page.evaluate(() => {
    const vw = window.innerWidth;
    const vh = window.innerHeight;
    const overflowX = Math.max(0, document.documentElement.scrollWidth - vw);

    const isAllowedOverflowParent = (el: Element): boolean => {
      let cur: Element | null = el;
      while (cur) {
        if (cur.getAttribute('data-qa-overflow-ok') === 'true') return true;
        cur = cur.parentElement;
      }
      return false;
    };

    const clippedButtons: string[] = [];
    const zeroSizedControls: string[] = [];
    const parentOverflowErrors: string[] = [];
    const verticalTextClips: string[] = [];
    const segmentedParityErrors: string[] = [];
    const rowOverlapErrors: string[] = [];
    const menuOverflowErrors: string[] = [];

    // 1. Viewport & size checks on buttons/switches
    document.querySelectorAll('button, [role="button"], [role="switch"]').forEach((el) => {
      const rect = el.getBoundingClientRect();
      const style = window.getComputedStyle(el);
      if (style.display === 'none' || style.visibility === 'hidden' || style.opacity === '0') return;
      if (rect.width === 0 && rect.height === 0) return;

      const label =
        el.getAttribute('aria-label') ||
        el.textContent?.trim().slice(0, 24) ||
        el.tagName.toLowerCase();

      if (rect.width < 12 || rect.height < 12) {
        zeroSizedControls.push(`${label} (${Math.round(rect.width)}x${Math.round(rect.height)})`);
      }

      if (!isAllowedOverflowParent(el) && (rect.right > vw + 2 || rect.left < -2)) {
        clippedButtons.push(`${label} [left=${Math.round(rect.left)}, right=${Math.round(rect.right)}, vw=${vw}]`);
      }
    });

    // 2. Assertion A: Parent-bounds containment inside cards/glass containers
    document.querySelectorAll('.lg-glass, .squircle-card').forEach((card) => {
      if (card.tagName === 'BUTTON' || card.closest('button') || card.closest('.lg-stepper')) return;
      const pRect = card.getBoundingClientRect();
      const pStyle = window.getComputedStyle(card);
      if (pStyle.display === 'none' || pStyle.visibility === 'hidden' || pRect.width < 20) return;
      if (card.closest('[data-qa-overflow-ok="true"]')) return;

      card.querySelectorAll('button, .lg-button, .lg-btn, [data-qa], p, h1, h2, h3').forEach((child) => {
        if (child === card || child.closest('[data-qa-overflow-ok="true"]') || child.closest('.lg-menu-card')) return;
        const cRect = child.getBoundingClientRect();
        const cStyle = window.getComputedStyle(child);
        if (cStyle.display === 'none' || cStyle.visibility === 'hidden' || cRect.width === 0) return;
        if (cRect.left < pRect.left - 2 || cRect.right > pRect.right + 2) {
          const name = child.getAttribute('aria-label') || child.textContent?.trim().slice(0, 24) || child.tagName;
          parentOverflowErrors.push(
            `${name} [${Math.round(cRect.left)}..${Math.round(cRect.right)}] > parent [${Math.round(pRect.left)}..${Math.round(pRect.right)}]`
          );
        }
      });
    });

    // 3. Assertion B: Vertical & horizontal text clipping inside buttons & segment labels
    document.querySelectorAll('button:not([role="switch"]), .lg-button, .lg-btn, .lg-tab, .segment-fa').forEach((el) => {
      const rect = el.getBoundingClientRect();
      const style = window.getComputedStyle(el);
      if (style.display === 'none' || style.visibility === 'hidden' || rect.width === 0 || rect.height === 0) return;
      if (el.closest('[data-qa-overflow-ok="true"]')) return;
      // Icon-only buttons have no textContent; Glisse's .lg-glass rim uses inset: -1.5px (scrollH=43 on 40px button)
      if (!el.textContent?.trim()) return;

      const htmlEl = el as HTMLElement;
      const sh = htmlEl.scrollHeight;
      const ch = htmlEl.clientHeight;
      const sw = htmlEl.scrollWidth;
      const cw = htmlEl.clientWidth;

      if (ch > 0 && sh > ch + 2) {
        const label = el.getAttribute('aria-label') || el.textContent?.trim().slice(0, 24) || el.tagName;
        verticalTextClips.push(`${label} (scrollH=${sh} > clientH=${ch})`);
      }
      // Check horizontal text overflow on non-ellipsis buttons (ellipsis segments intentionally truncate with ...)
      if (cw > 0 && style.textOverflow !== 'ellipsis' && sw > cw + 3) {
        const label = el.getAttribute('aria-label') || el.textContent?.trim().slice(0, 24) || el.tagName;
        verticalTextClips.push(`${label} (scrollW=${sw} > clientW=${cw})`);
      }
    });

    // 4. Assertion C: Glisse SegmentedControl dual-layer parity check
    document.querySelectorAll('[data-qa="segmented-control"]').forEach((host) => {
      const baseLayer = host.querySelector('.lg-tab-labels:not(.lg-tab-lensed)') as HTMLElement | null;
      const lensedLayer = host.querySelector('.lg-tab-lensed') as HTMLElement | null;
      if (!baseLayer || !lensedLayer) return;

      const bRect = baseLayer.getBoundingClientRect();
      const lRect = lensedLayer.getBoundingClientRect();
      if (Math.abs(bRect.width - lRect.width) > 2) {
        segmentedParityErrors.push(
          `Layer width mismatch: base=${Math.round(bRect.width)} vs lensed=${Math.round(lRect.width)}`
        );
      }
      if (Math.abs(bRect.left - lRect.left) > 2) {
        segmentedParityErrors.push(
          `Layer left mismatch: base=${Math.round(bRect.left)} vs lensed=${Math.round(lRect.left)}`
        );
      }

      const baseTabs = Array.from(baseLayer.querySelectorAll('.lg-tab'));
      const lensedTabs = Array.from(lensedLayer.querySelectorAll('.lg-tab-copy'));
      if (baseTabs.length === lensedTabs.length) {
        for (let i = 0; i < baseTabs.length; i++) {
          const r1 = baseTabs[i].getBoundingClientRect();
          const r2 = lensedTabs[i].getBoundingClientRect();
          if (Math.abs(r1.left - r2.left) > 2 || Math.abs(r1.width - r2.width) > 2) {
            segmentedParityErrors.push(
              `Tab[${i}] mismatch: base=[${Math.round(r1.left)},w=${Math.round(r1.width)}] vs lensed=[${Math.round(r2.left)},w=${Math.round(r2.width)}]`
            );
          }
        }
      }
    });

    // 5. Assertion D: List row zero-overlap check (contact rows & headers)
    const listRows = Array.from(
      document.querySelectorAll('[data-qa="contact-row"], [data-qa="contact-header"]')
    )
      .map((el) => ({
        el,
        rect: el.getBoundingClientRect(),
      }))
      .filter((x) => x.rect.height > 0)
      .sort((a, b) => a.rect.top - b.rect.top);

    for (let i = 0; i < listRows.length - 1; i++) {
      const curr = listRows[i];
      const next = listRows[i + 1];
      if (curr.rect.bottom > next.rect.top + 1) {
        rowOverlapErrors.push(
          `Row[${i}] bottom=${Math.round(curr.rect.bottom)} overlaps Row[${i + 1}] top=${Math.round(next.rect.top)}`
        );
      }
    }

    // 6. Inputs check
    const offscreenInputs: string[] = [];
    document.querySelectorAll('input, textarea').forEach((el) => {
      const rect = el.getBoundingClientRect();
      const style = window.getComputedStyle(el);
      if (style.display === 'none' || style.visibility === 'hidden') return;
      if (rect.width === 0 || rect.height === 0) return;
      if (rect.right > vw + 2 || rect.left < -2 || rect.bottom > vh + 200) {
        const label = el.getAttribute('placeholder') || el.getAttribute('aria-label') || 'input';
        offscreenInputs.push(
          `${label} [left=${Math.round(rect.left)}, right=${Math.round(rect.right)}, bottom=${Math.round(rect.bottom)}]`
        );
      }
    });

    // 7. Open Glisse <Menu> cards must remain strictly within [2, vw - 2]
    document.querySelectorAll('.lg-menu-card[data-phase="open"]').forEach((menuEl) => {
      const mRect = menuEl.getBoundingClientRect();
      if (mRect.width === 0) return;
      if (mRect.left < 2 || mRect.right > vw - 2) {
        menuOverflowErrors.push(
          `Menu card overflow [left=${Math.round(mRect.left)}, right=${Math.round(mRect.right)}, vw=${vw}]`
        );
      }
    });

    return {
      overflowX,
      clippedButtons,
      offscreenInputs,
      zeroSizedControls,
      parentOverflowErrors,
      verticalTextClips,
      segmentedParityErrors,
      rowOverlapErrors,
      menuOverflowErrors,
    };
  });
}

export async function assertTopMenuNotOccluded(page: Page): Promise<boolean> {
  return page.evaluate(() => {
    const openMenu = document.querySelector('.lg-menu-card[data-phase="open"]');
    if (!openMenu) return true;
    const r = openMenu.getBoundingClientRect();
    const cx = Math.min(window.innerWidth - 4, Math.max(4, r.left + r.width / 2));
    const cy = Math.min(window.innerHeight - 4, Math.max(4, r.top + r.height / 2));
    const hit = document.elementFromPoint(cx, cy);
    return Boolean(hit && (openMenu.contains(hit) || hit.closest('.lg-menu-card') === openMenu));
  });
}
