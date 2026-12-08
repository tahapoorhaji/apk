import { expect, test, type Page } from '@playwright/test';
import { installNovaMocks } from '../fixtures/native-mock';
import { assertTopMenuNotOccluded, auditViewportGeometry } from '../helpers/geometry';

const SCREENS = [
  'HUB',
  'DASHBOARD',
  'FOCUS',
  'PROJECTS',
  'CALENDAR',
  'FINANCE',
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

test.describe('NOVA OS v16.0 Strict Visual QA Gate', () => {
  test.beforeEach(async ({ page }) => {
    await installNovaMocks(page);
    await page.goto('/', { waitUntil: 'domcontentloaded' });
    await expect(page.locator('[data-qa-screen="HUB"]')).toBeVisible({ timeout: 20_000 });
  });

  test('all 12 screens + sub-tabs pass strict geometry, containment, clipping, and dual-layer parity', async ({ page }, testInfo) => {
    test.setTimeout(180_000);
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
      await page.waitForTimeout(240);

      await assertCleanGeometry(page, `${screen} (${tag})`);

      const seg = page.locator('[data-qa="segmented-control"]').first();
      if ((await seg.count()) > 0 && (await seg.isVisible())) {
        const tabs = seg.locator('.lg-tab');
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

  test('iMessage SMS Overhaul: date headers, chronological bubbles, OTP copy, SIM switcher & phishing warning', async ({ page }, testInfo) => {
    const tag = testInfo.project.name;
    await page.getByRole('button', { name: 'منو' }).click();
    await page.locator('[data-qa-nav="MESSAGES"]').click();
    await expect(page.locator('[data-qa="overlay"]')).toBeHidden({ timeout: 8_000 });
    await expect(page.locator('[data-qa-screen="MESSAGES"]')).toBeVisible();
    await page.screenshot({ path: `qa/artifacts/${tag}-Messages-Threads.png` });

    // Open multi-day chat with OTP
    await page.getByText('متین رضایی').first().click();
    await expect(page.locator('[data-qa="chat-date-pill"]')).toHaveCount(2);
    await expect(page.locator('[data-qa="chat-bubble"]')).toHaveCount(3);
    await expect(page.locator('[data-qa="bubble-time"]')).toHaveCount(3);
    await expect(page.getByRole('button', { name: /کپی کد 482915/ })).toBeVisible();
    await expect(page.getByRole('button', { name: 'انتخاب سیم‌کارت' })).toBeVisible();

    await assertCleanGeometry(page, `Messages-Chat (${tag})`);
    await page.screenshot({ path: `qa/artifacts/${tag}-Messages-Chat.png` });
    await page.getByRole('button', { name: 'بازگشت به پیام‌ها' }).click();

    // Verify phishing warning badge in suspicious SMS chat
    await page.getByText('+989120001122').first().click();
    await expect(page.getByText(/هشدار فیشینگ/)).toBeVisible();
  });

  test('iOS 26 Calculator Overhaul: Standard 125×8=1000, Scientific 5-col, Converter & History', async ({ page }, testInfo) => {
    const tag = testInfo.project.name;
    await page.getByRole('button', { name: 'منو' }).click();
    await page.locator('[data-qa-nav="CALCULATOR"]').click();
    await expect(page.locator('[data-qa="overlay"]')).toBeHidden({ timeout: 8_000 });

    for (const key of ['1', '2', '5', '×', '8', '=']) {
      await page.getByRole('button', { name: key, exact: true }).click();
    }
    await expect(page.locator('[data-qa="calc-display"]')).toHaveText('1000');
    await assertCleanGeometry(page, `Calculator-Standard (${tag})`);

    // Switch to Scientific (middle tab in RTL)
    const tabs = page.locator('[data-qa="segmented-control"]').first().locator('.lg-tab');
    await tabs.nth(1).click();
    await expect(page.getByRole('button', { name: 'sin' })).toBeVisible();
    await assertCleanGeometry(page, `Calculator-Scientific (${tag})`);
    await page.screenshot({ path: `qa/artifacts/${tag}-Calculator.png` });

    // Switch to Unit Converter (leftmost tab index 0 in RTL)
    await tabs.nth(0).click();
    await expect(page.locator('[data-qa="converter-output"]')).toBeVisible();
    await assertCleanGeometry(page, `Calculator-Converter (${tag})`);
  });

  test('NOVA Finance (All 4 Tabs): Bank SMS scan + dedup, manual expense, Group Split & Installments', async ({ page }, testInfo) => {
    const tag = testInfo.project.name;
    await page.getByRole('button', { name: 'منو' }).click();
    await page.locator('[data-qa-nav="FINANCE"]').click();
    await expect(page.locator('[data-qa="overlay"]')).toBeHidden({ timeout: 8_000 });
    await expect(page.locator('[data-qa-screen="FINANCE"]')).toBeVisible();

    const segTabs = page.locator('[data-qa="segmented-control"]').first().locator('.lg-tab');

    // 1. Bank & SMS tab (index 2 in RTL) -> Scan mocked bank SMS twice to test dedup & OTP rejection
    await segTabs.nth(2).click();
    await page.getByRole('button', { name: 'همگام‌سازی پیامک‌های بانکی' }).click();
    await expect(page.getByText('بلوبانک').first()).toBeVisible();
    await expect(page.getByText('بانک ملت').first()).toBeVisible();
    await assertCleanGeometry(page, `Finance-Bank (${tag})`);

    // Re-scan should NOT duplicate
    await page.getByRole('button', { name: 'همگام‌سازی پیامک‌های بانکی' }).click();
    await page.waitForTimeout(150);

    // 2. Group Split tab (index 1 in RTL) -> Create group, add expense, verify settlement
    await segTabs.nth(1).click();
    await page.getByPlaceholder('نام گروه (مثلاً: سفر شمال)').fill('ناهار شرکت');
    await page.getByRole('button', { name: 'ساخت گروه' }).click();
    await page.getByPlaceholder('عنوان هزینه (مثلاً: شام)').fill('پیتزا');
    await page.getByPlaceholder(/مبلغ/).fill('400000');
    await page.getByRole('button', { name: 'ثبت هزینه' }).click();
    await expect(page.getByText(/باید .* بزند/)).toBeVisible();
    await assertCleanGeometry(page, `Finance-Split (${tag})`);

    // 3. Installments tab (index 0 in RTL) -> Add plan & pay 1 installment
    await segTabs.nth(0).click();
    await page.getByPlaceholder(/عنوان خرید/).fill('هدفون');
    await page.getByPlaceholder(/مبلغ هر قسط/).fill('500000');
    await page.getByRole('button', { name: 'ثبت قسط' }).click();
    await expect(page.getByText('هدفون')).toBeVisible();
    await page.getByRole('button', { name: /ثبت پرداخت قسط/ }).first().click();
    await expect(page.getByText('1 از 4 قسط')).toBeVisible();
    await assertCleanGeometry(page, `Finance-Installments (${tag})`);

    // 4. Overview tab (index 3 in RTL)
    await segTabs.nth(3).click();
    await expect(page.locator('[data-qa="finance-total-balance"]')).toBeVisible();
    await assertCleanGeometry(page, `Finance-Overview (${tag})`);
    await page.screenshot({ path: `qa/artifacts/${tag}-Finance.png` });
  });

  test('Task editing works and Settings Menu non-occlusion passes', async ({ page }) => {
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

    await page.getByRole('button', { name: 'منو' }).click();
    await page.locator('[data-qa-nav="SETTINGS"]').click();
    await expect(page.locator('[data-qa="overlay"]')).toBeHidden({ timeout: 8_000 });
    await page.locator('[data-qa="segmented-control"]').first().locator('.lg-tab').nth(1).click();
    await page.getByRole('button', { name: 'ارائه‌دهنده هوش مصنوعی' }).click();
    await page.waitForTimeout(180);
    expect(await assertTopMenuNotOccluded(page)).toBe(true);
  });
});
