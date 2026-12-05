import type { Page } from '@playwright/test';

export interface GeometryAuditResult {
  overflowX: number;
  clippedButtons: string[];
  offscreenInputs: string[];
  zeroSizedControls: string[];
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

    const offscreenInputs: string[] = [];
    document.querySelectorAll('input, textarea').forEach((el) => {
      const rect = el.getBoundingClientRect();
      const style = window.getComputedStyle(el);
      if (style.display === 'none' || style.visibility === 'hidden') return;
      if (rect.width === 0 || rect.height === 0) return;
      if (rect.right > vw + 2 || rect.left < -2 || rect.bottom > vh + 200) {
        const label = el.getAttribute('placeholder') || el.getAttribute('aria-label') || 'input';
        offscreenInputs.push(`${label} [left=${Math.round(rect.left)}, right=${Math.round(rect.right)}, bottom=${Math.round(rect.bottom)}]`);
      }
    });

    return { overflowX, clippedButtons, offscreenInputs, zeroSizedControls };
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
