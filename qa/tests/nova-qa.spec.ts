import { expect, test, type Page } from '@playwright/test';
import { installNovaMocks } from '../fixtures/native-mock';
import { assertTopMenuNotOccluded, auditViewportGeometry } from '../helpers/geometry';

const SCREENS = [
  'HUB',
  'DASHBOARD',
  'FOCUS',
  'PROJECTS',
  'CALENDAR',
  'CALCULATOR',
  'COMMS',
  'MESSAGES',
  'SOS',
  'CAPABILITIES',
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
}

test.describe('NOVA OS v14.5 Strict Visual QA Gate', () => {
  test.beforeEach(async ({ page }) => {
    await installNovaMocks(page);
    await page.goto('/', { waitUntil: 'domcontentloaded' });
    await expect(page.locator('[data-qa-screen="HUB"]')).toBeVisible({ timeout: 20_000 });
  });

  test('all 10 screens + sub-tabs pass strict geometry, containment, clipping, and dual-layer parity', async ({ page }, testInfo) => {
    test.setTimeout(150_000);
    const errors: string[] = [];
    page.on('pageerror', (err) => errors.push(err.message));
    const tag = testInfo.project.name;

    for (const screen of SCREENS) {
      if (screen !== 'HUB') {
        await page.getByRole('button', { name: 'منو' }).click();
        await expect(page.locator(`[data-qa-nav="${screen}"]`)).toBeVisible();
        await page.locator(`[data-qa-nav="${screen}"]`).click();
        await expect(page.locator('[data-qa="overlay"]')).toBeHidden({ timeout: 8_000 });
      }
      await expect(page.locator(`[data-qa-screen="${screen}"]`)).toBeVisible();
      await page.waitForTimeout(260);

      await assertCleanGeometry(page, `${screen} (${tag})`);

      // Crawl all segmented tabs on screens that have them
      const seg = page.locator('[data-qa="segmented-control"]').first();
      if ((await seg.count()) > 0 && (await seg.isVisible())) {
        const tabs = seg.locator('.lg-tab');
        const tabCount = await tabs.count();
        for (let i = 0; i < tabCount; i++) {
          const tab = tabs.nth(i);
          if (!(await tab.isVisible())) continue;
          await tab.click();
          await page.waitForTimeout(240);
          await assertCleanGeometry(page, `${screen} tab#${i} (${tag})`);
        }
      }
    }

    expect(errors, 'Uncaught page errors').toEqual([]);
  });

  test('iOS 26 Phone Liquid Glass dialpad, Contacts zero-overlap, and screenshots', async ({ page }, testInfo) => {
    const tag = testInfo.project.name;
    await page.getByRole('button', { name: 'منو' }).click();
    await page.locator('[data-qa-nav="COMMS"]').click();
    await expect(page.locator('[data-qa="overlay"]')).toBeHidden({ timeout: 8_000 });
    await expect(page.locator('[data-qa-screen="COMMS"]')).toBeVisible();

    for (const d of ['0', '9', '1', '2', '3', '4', '5', '6']) {
      await page.getByRole('button', { name: d, exact: true }).click();
    }
    await expect(page.getByText('متین رضایی')).toBeVisible();
    await assertCleanGeometry(page, `Phone-Keypad (${tag})`);
    await page.screenshot({ path: `qa/artifacts/${tag}-Phone-Keypad.png` });

    // Switch to Contacts tab (middle tab in RTL) and check zero-overlap with 15 contacts
    const tabs = page.locator('[data-qa="segmented-control"]').first().locator('.lg-tab');
    await tabs.nth(1).click();
    await expect(page.getByPlaceholder('جستجو در مخاطبین...')).toBeVisible();
    await page.waitForTimeout(250);
    await assertCleanGeometry(page, `Phone-Contacts (${tag})`);
    await page.screenshot({ path: `qa/artifacts/${tag}-Phone-Contacts.png` });
  });

  test('Messages hub threads, anti-phishing badge, and quick compose fit cleanly', async ({ page }, testInfo) => {
    const tag = testInfo.project.name;
    await page.getByRole('button', { name: 'منو' }).click();
    await page.locator('[data-qa-nav="MESSAGES"]').click();
    await expect(page.locator('[data-qa="overlay"]')).toBeHidden({ timeout: 8_000 });
    await expect(page.locator('[data-qa-screen="MESSAGES"]')).toBeVisible();

    // Open suspicious phishing SMS thread and verify warning badge
    await page.getByText('+989120001122').first().click();
    await expect(page.getByText(/هشدار فیشینگ/)).toBeVisible();
    await assertCleanGeometry(page, `Messages-Chat (${tag})`);
    await page.getByRole('button', { name: 'بازگشت به پیام‌ها' }).click();

    // Switch to Compose tab (index 0 in RTL reversed array)
    await page.locator('[data-qa="segmented-control"]').first().locator('.lg-tab').nth(0).click();
    const input = page.getByPlaceholder('نام مخاطب یا شماره...');
    await input.fill('دکتر');
    await page.waitForTimeout(220);
    await page.getByRole('button', { name: /دکتر محمدحسین/ }).click();
    await page.getByRole('button', { name: 'الان می‌رسم' }).click();
    await expect(page.locator('textarea')).toHaveValue('الان می‌رسم');

    await assertCleanGeometry(page, `Messages (${tag})`);
    await page.screenshot({ path: `qa/artifacts/${tag}-Messages.png` });
  });

  test('Task editing works and persists updated title on Dashboard', async ({ page }) => {
    await page.getByRole('button', { name: 'منو' }).click();
    await page.locator('[data-qa-nav="DASHBOARD"]').click();
    await expect(page.locator('[data-qa="overlay"]')).toBeHidden({ timeout: 8_000 });

    const quickInput = page.getByPlaceholder('ماموریت جدید بنویس...');
    await quickInput.fill('تسک اولیه تست');
    await quickInput.press('Enter');
    await expect(page.getByText('تسک اولیه تست').first()).toBeVisible();

    await page.getByRole('button', { name: 'ویرایش ماموریت' }).first().click();
    const titleInput = page.getByPlaceholder('عنوان ماموریت');
    await expect(titleInput).toBeVisible();
    await titleInput.fill('تسک ویرایش‌شده تایید');
    await page.getByRole('button', { name: 'ذخیره تغییرات' }).click();
    await expect(page.getByText('تسک ویرایش‌شده تایید').first()).toBeVisible();
  });

  test('iOS 26 Calculator evaluates 125 × 8 = 1000, scientific panel & history sheet', async ({ page }, testInfo) => {
    const tag = testInfo.project.name;
    await page.getByRole('button', { name: 'منو' }).click();
    await page.locator('[data-qa-nav="CALCULATOR"]').click();
    await expect(page.locator('[data-qa="overlay"]')).toBeHidden({ timeout: 8_000 });
    await expect(page.locator('[data-qa-screen="CALCULATOR"]')).toBeVisible();

    for (const key of ['1', '2', '5', '×', '8', '=']) {
      await page.getByRole('button', { name: key, exact: true }).click();
    }
    await expect(page.locator('[data-qa="calc-display"]')).toHaveText('1000');

    await page.getByRole('button', { name: 'حالت علمی' }).click();
    await expect(page.getByRole('button', { name: 'sin(' })).toBeVisible();
    await assertCleanGeometry(page, `Calculator (${tag})`);
    await page.screenshot({ path: `qa/artifacts/${tag}-Calculator.png` });

    await page.getByRole('button', { name: 'تاریخچه محاسبات' }).click();
    await expect(page.getByText('125×8')).toBeVisible();
  });

  test('Settings & Capabilities segmented parity, reset button, and Menu non-occlusion', async ({ page }, testInfo) => {
    const tag = testInfo.project.name;
    await page.getByRole('button', { name: 'منو' }).click();
    await page.locator('[data-qa-nav="CAPABILITIES"]').click();
    await expect(page.locator('[data-qa="overlay"]')).toBeHidden({ timeout: 8_000 });
    await page.waitForTimeout(200);
    await assertCleanGeometry(page, `Capabilities (${tag})`);
    await page.screenshot({ path: `qa/artifacts/${tag}-Capabilities.png` });

    await page.getByRole('button', { name: 'منو' }).click();
    await page.locator('[data-qa-nav="SETTINGS"]').click();
    await expect(page.locator('[data-qa="overlay"]')).toBeHidden({ timeout: 8_000 });
    await page.waitForTimeout(200);
    await assertCleanGeometry(page, `Settings-General (${tag})`);
    await page.screenshot({ path: `qa/artifacts/${tag}-Settings.png` });

    const tabs = page.locator('[data-qa="segmented-control"]').first().locator('.lg-tab');
    await tabs.nth(1).click();
    await page.waitForTimeout(200);

    const aiTrigger = page.getByRole('button', { name: 'ارائه‌دهنده هوش مصنوعی' });
    await expect(aiTrigger).toBeVisible();
    await aiTrigger.click();
    await page.waitForTimeout(180);
    const notOccluded = await assertTopMenuNotOccluded(page);
    expect(notOccluded, 'Open Glisse Menu should not be occluded by sibling cards').toBe(true);
  });
});
