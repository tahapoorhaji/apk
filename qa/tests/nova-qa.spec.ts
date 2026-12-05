import { expect, test } from '@playwright/test';
import { installNovaMocks } from '../fixtures/native-mock';
import { assertTopMenuNotOccluded, auditViewportGeometry } from '../helpers/geometry';

const SCREENS = [
  'HUB',
  'DASHBOARD',
  'FOCUS',
  'PROJECTS',
  'CALENDAR',
  'COMMS',
  'MESSAGES',
  'SOS',
  'CAPABILITIES',
  'SETTINGS',
] as const;

test.describe('NOVA OS v14 Mobile QA Gate', () => {
  test.beforeEach(async ({ page }) => {
    await installNovaMocks(page);
    await page.goto('/', { waitUntil: 'domcontentloaded' });
    await expect(page.locator('[data-qa-screen="HUB"]')).toBeVisible({ timeout: 20_000 });
  });

  test('navigates all 10 screens cleanly with zero horizontal overflow or clipped controls', async ({ page }) => {
    const errors: string[] = [];
    page.on('pageerror', (err) => errors.push(err.message));

    for (const screen of SCREENS) {
      if (screen !== 'HUB') {
        await page.getByRole('button', { name: 'منو' }).click();
        await expect(page.locator(`[data-qa-nav="${screen}"]`)).toBeVisible();
        await page.locator(`[data-qa-nav="${screen}"]`).click();
        await expect(page.locator('[data-qa="overlay"]')).toHaveCount(0);
      }
      await expect(page.locator(`[data-qa-screen="${screen}"]`)).toBeVisible();
      await page.waitForTimeout(150);

      const audit = await auditViewportGeometry(page);
      expect(audit.overflowX, `Horizontal overflow on ${screen}`).toBeLessThanOrEqual(2);
      expect(audit.clippedButtons, `Clipped buttons on ${screen}`).toEqual([]);
      expect(audit.offscreenInputs, `Offscreen inputs on ${screen}`).toEqual([]);
      expect(audit.zeroSizedControls, `Zero-sized controls on ${screen}`).toEqual([]);
    }

    expect(errors, 'Uncaught page errors').toEqual([]);
  });

  test('Switch polarity & SegmentedControl RTL indicator geometry on Settings', async ({ page }) => {
    await page.getByRole('button', { name: 'منو' }).click();
    await page.locator('[data-qa-nav="SETTINGS"]').click();
    await expect(page.locator('[data-qa-screen="SETTINGS"]')).toBeVisible();

    const seg = page.locator('[data-qa="segmented-control"]').first();
    await expect(seg).toBeVisible();
    const tabs = seg.locator('[role="radio"], [role="tab"], button');
    const count = await tabs.count();
    expect(count).toBeGreaterThanOrEqual(2);

    // Verify setting-row switches are rendered with ltr wrapper inside rtl row on General tab
    const switchCount = await page.locator('.setting-row-switch [role="switch"]').count();
    expect(switchCount).toBeGreaterThanOrEqual(1);

    // Click second tab and verify aria-checked updates
    await tabs.nth(1).click();
    await expect(tabs.nth(1)).toHaveAttribute('aria-checked', 'true');
  });

  test('Menu dropdown stacking is never occluded by sibling glass cards', async ({ page }) => {
    await page.getByRole('button', { name: 'منو' }).click();
    await page.locator('[data-qa-nav="SETTINGS"]').click();
    await page.locator('[data-qa="segmented-control"]').first().locator('[role="radio"], [role="tab"], button').nth(1).click();

    const aiTrigger = page.getByRole('button', { name: 'ارائه‌دهنده هوش مصنوعی' });
    await expect(aiTrigger).toBeVisible();
    await aiTrigger.click();
    await page.waitForTimeout(180);

    const notOccluded = await assertTopMenuNotOccluded(page);
    expect(notOccluded, 'Open Glisse Menu should not be occluded by sibling cards').toBe(true);
  });

  test('iOS 26 Phone dialpad, T9/digit match, Contacts & Recents tabs work', async ({ page }) => {
    await page.getByRole('button', { name: 'منو' }).click();
    await page.locator('[data-qa-nav="COMMS"]').click();
    await expect(page.locator('[data-qa-screen="COMMS"]')).toBeVisible();

    await page.getByRole('button', { name: '0', exact: true }).click();
    await page.getByRole('button', { name: '9', exact: true }).click();
    await page.getByRole('button', { name: '1', exact: true }).click();
    await expect(page.getByText('متین رضایی')).toBeVisible();

    // Switch to Contacts tab
    await page.locator('[data-qa="segmented-control"]').first().locator('[role="radio"], [role="tab"], button').nth(1).click();
    await expect(page.getByPlaceholder('جستجو در مخاطبین...')).toBeVisible();

    // Switch to Recents tab
    await page.locator('[data-qa="segmented-control"]').first().locator('[role="radio"], [role="tab"], button').nth(0).click();
    await expect(page.locator('[data-qa-screen="COMMS"]')).toBeVisible();
  });

  test('Messages hub recipient chips, channel rail, and quick reply', async ({ page }) => {
    await page.getByRole('button', { name: 'منو' }).click();
    await page.locator('[data-qa-nav="MESSAGES"]').click();
    await expect(page.locator('[data-qa-screen="MESSAGES"]')).toBeVisible();

    const input = page.getByPlaceholder('نام مخاطب یا شماره...');
    await input.fill('متین');
    await page.waitForTimeout(220);
    await page.getByRole('button', { name: /متین رضایی/ }).click();
    await page.getByRole('button', { name: 'الان می‌رسم' }).click();
    await expect(page.locator('textarea')).toHaveValue('الان می‌رسم');
  });
});
