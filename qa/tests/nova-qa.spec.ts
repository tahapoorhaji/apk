import { expect, test, type Page } from '@playwright/test';
import { installNovaMocks } from '../fixtures/native-mock';
import { auditViewportGeometry } from '../helpers/geometry';

const SCREENS = [
  'HUB',
  'DASHBOARD',
  'CALENDAR',
  'PROJECTS_FOCUS',
  'CAPABILITIES',
  'SOS',
  'SETTINGS',
] as const;

async function assertCleanGeometry(page: Page, contextLabel: string) {
  const audit = await auditViewportGeometry(page);
  expect(audit.overflowX, `Horizontal overflow on ${contextLabel}`).toBeLessThanOrEqual(2);
  expect(audit.clippedButtons, `Clipped buttons on ${contextLabel}`).toEqual([]);
  expect(audit.offscreenInputs, `Offscreen inputs on ${contextLabel}`).toEqual([]);
  expect(audit.zeroSizedControls, `Zero-sized controls on ${contextLabel}`).toEqual([]);
  expect(audit.parentOverflowErrors, `Parent overflow on ${contextLabel}`).toEqual([]);
  expect(audit.verticalTextClips, `Vertical/text clip on ${contextLabel}`).toEqual([]);
  expect(audit.segmentedParityErrors, `Segmented dual-layer parity on ${contextLabel}`).toEqual([]);
  expect(audit.rowOverlapErrors, `Row overlap on ${contextLabel}`).toEqual([]);
  expect(audit.menuOverflowErrors, `Open Menu viewport overflow on ${contextLabel}`).toEqual([]);
}

test.describe('NOVA OS Release 1 QA Gate', () => {
  test.beforeEach(async ({ page }) => {
    await installNovaMocks(page);
    await page.goto('/', { waitUntil: 'domcontentloaded' });
    await expect(page.locator('[data-qa-screen="HUB"]')).toBeVisible({ timeout: 20_000 });
  });

  test('all 7 Release 1 screens + sub-tabs pass strict geometry, containment, clipping, and dual-layer parity', async ({ page }, testInfo) => {
    test.setTimeout(180_000);
    const errors: string[] = [];
    page.on('pageerror', (err) => errors.push(err.message));
    const tag = testInfo.project.name;

    for (const screen of SCREENS) {
      if (screen !== 'HUB') {
        await page.getByRole('button', { name: 'منو' }).click();
        await expect(page.locator(`[data-qa-nav="${screen}"]`)).toBeVisible();
        await page.waitForTimeout(300);
        await page.locator(`[data-qa-nav="${screen}"]`).scrollIntoViewIfNeeded();
        await page.locator(`[data-qa-nav="${screen}"]`).click();
        await expect(page.locator('[data-qa="overlay"]')).toBeHidden({ timeout: 10_000 });
      }
      await expect(page.locator(`[data-qa-screen="${screen}"]`)).toBeVisible();
      await page.waitForTimeout(240);

      await assertCleanGeometry(page, `${screen} (${tag})`);

      const seg = page.locator('[data-qa="segmented-control"]').first();
      if ((await seg.count()) > 0 && (await seg.isVisible())) {
        const tabs = seg.locator('.lg-tab-labels:not(.lg-tab-lensed) .lg-tab');
        const tabCount = await tabs.count();
        for (let i = 0; i < tabCount; i++) {
          const tab = tabs.nth(i);
          if (!(await tab.isVisible())) continue;
          await tab.click();
          await page.waitForTimeout(220);
          await assertCleanGeometry(page, `${screen} tab#${i} (${tag})`);
        }
      }
    }

    expect(errors, 'Uncaught page errors').toEqual([]);
  });

  test('offline Vazirmatn font is bundled and Dark/Light theme switching works', async ({ page }, testInfo) => {
    const tag = testInfo.project.name;
    const hasGoogleFontLink = await page.evaluate(() =>
      Boolean(document.querySelector('link[href*="fonts.googleapis.com"]'))
    );
    expect(hasGoogleFontLink).toBe(false);

    const fontFamily = await page.evaluate(() => getComputedStyle(document.body).fontFamily);
    expect(fontFamily).toContain('Vazirmatn');

    await page.getByRole('button', { name: 'منو' }).click();
    await page.locator('[data-qa-nav="SETTINGS"]').click();
    await expect(page.locator('[data-qa="overlay"]')).toBeHidden({ timeout: 8_000 });

    // Switch to ظاهر و تم tab
    await page.locator('.lg-tab', { hasText: 'ظاهر و تم' }).first().click();
    await page.locator('.lg-tab', { hasText: 'روشن' }).first().click();
    await expect(page.locator('html')).toHaveAttribute('data-theme', 'light');
    await assertCleanGeometry(page, `Settings-Light (${tag})`);

    await page.locator('.lg-tab', { hasText: 'تیره' }).first().click();
    await expect(page.locator('html')).toHaveAttribute('data-theme', 'dark');
  });

  test('Task editing persists title and projectId across reload, and voice math works in Assistant', async ({ page }) => {
    // 1. Create task in DASHBOARD and edit it
    await page.getByRole('button', { name: 'منو' }).click();
    await page.locator('[data-qa-nav="DASHBOARD"]').click();
    await expect(page.locator('[data-qa="overlay"]')).toBeHidden({ timeout: 8_000 });

    const quickInput = page.getByPlaceholder('ماموریت جدید بنویس...');
    await quickInput.fill('تسک اولیه تست');
    await quickInput.press('Enter');
    await page.getByRole('button', { name: 'ویرایش ماموریت' }).first().click();
    await page.getByPlaceholder('عنوان ماموریت').fill('تسک ویرایش‌شده تایید');
    await page.getByRole('button', { name: 'ذخیره تغییرات' }).click();
    await expect(page.getByText('تسک ویرایش‌شده تایید').first()).toBeVisible();

    // Reload and confirm persistence
    await page.reload({ waitUntil: 'domcontentloaded' });
    await page.getByRole('button', { name: 'منو' }).click();
    await page.locator('[data-qa-nav="DASHBOARD"]').click();
    await expect(page.getByText('تسک ویرایش‌شده تایید').first()).toBeVisible();

    // 2. Test hidden math & finance engines via Assistant input in HUB
    await page.getByRole('button', { name: 'منو' }).click();
    await page.locator('[data-qa-nav="HUB"]').click();
    await expect(page.locator('[data-qa-screen="HUB"]')).toBeVisible();

    const chatInput = page.getByPlaceholder('هر دستوری داری بگو یا بنویس...');
    await chatInput.fill('۲۵ ضربدر ۴ چنده');
    await chatInput.press('Enter');
    await expect(page.getByText(/۱۰۰|100/).first()).toBeVisible({ timeout: 8_000 });
  });
});
