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
  expect(audit.menuOverflowErrors, `Open Menu viewport overflow on ${contextLabel}`).toEqual([]);
}

test.describe('NOVA OS v16.5 Strict Visual & UX QA Gate', () => {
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
        await page.waitForTimeout(320);
        await page.locator(`[data-qa-nav="${screen}"]`).scrollIntoViewIfNeeded();
        await page.locator(`[data-qa-nav="${screen}"]`).click();
        await expect(page.locator('[data-qa="overlay"]')).toBeHidden({ timeout: 10_000 });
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

  test('iMessage SMS Overhaul: pinned header on scroll, zero quick-reply clutter, OTP copy & phishing alert', async ({ page }, testInfo) => {
    const tag = testInfo.project.name;
    await page.getByRole('button', { name: 'منو' }).click();
    await page.locator('[data-qa-nav="MESSAGES"]').click();
    await expect(page.locator('[data-qa="overlay"]')).toBeHidden({ timeout: 8_000 });
    await expect(page.locator('[data-qa-screen="MESSAGES"]')).toBeVisible();
    await page.screenshot({ path: `qa/artifacts/${tag}-Messages-Threads.png` });

    await page.getByText('متین رضایی').first().click();
    await expect(page.locator('[data-qa="chat-date-pill"]')).toHaveCount(2);
    await expect(page.locator('[data-qa="chat-bubble"]')).toHaveCount(3);
    await expect(page.locator('[data-qa="bubble-time"]')).toHaveCount(3);
    await expect(page.getByRole('button', { name: /کپی کد 482915/ })).toBeVisible();
    await expect(page.getByRole('button', { name: 'انتخاب سیم‌کارت' })).toBeVisible();

    // Ensure QUICK_REPLIES rail is completely gone
    await expect(page.getByText('الان می‌رسم')).toHaveCount(0);

    // Ensure conversation header stays pinned while scrolling inner stream
    const header = page.locator('[data-qa="messages-pinned-header"]');
    const beforeBox = await header.boundingBox();
    await page.locator('[data-qa="messages-scroll-stream"]').evaluate((el) => {
      el.scrollTop = 200;
    });
    const afterBox = await header.boundingBox();
    expect(Math.abs((beforeBox?.y ?? 0) - (afterBox?.y ?? 0))).toBeLessThanOrEqual(2);

    await assertCleanGeometry(page, `Messages-Chat (${tag})`);
    await page.screenshot({ path: `qa/artifacts/${tag}-Messages-Chat.png` });
    await page.getByRole('button', { name: 'بازگشت به پیام‌ها' }).click();

    await page.getByText('+989120001122').first().click();
    await expect(page.getByText(/هشدار فیشینگ/)).toBeVisible();
  });

  test('iOS 26 Calculator & Converter Menu containment + Long-press micro-interactions', async ({ page }, testInfo) => {
    const tag = testInfo.project.name;
    await page.getByRole('button', { name: 'منو' }).click();
    await page.locator('[data-qa-nav="CALCULATOR"]').click();
    await expect(page.locator('[data-qa="overlay"]')).toBeHidden({ timeout: 8_000 });

    for (const key of ['1', '2', '5', '×', '8', '=']) {
      await page.getByRole('button', { name: key, exact: true }).click();
    }
    await expect(page.locator('[data-qa="calc-display"]')).toHaveText('1000');

    // Long-press ⌫ >800ms clears entire display to 0
    const backBtn = page.getByRole('button', { name: '⌫', exact: true });
    await backBtn.dispatchEvent('pointerdown');
    await page.waitForTimeout(880);
    await backBtn.dispatchEvent('pointerup');
    await expect(page.locator('[data-qa="calc-display"]')).toHaveText('0');

    await assertCleanGeometry(page, `Calculator-Standard (${tag})`);

    const tabs = page.locator('[data-qa="segmented-control"]').first().locator('.lg-tab');
    await tabs.nth(1).click();
    await expect(page.getByRole('button', { name: 'sin' })).toBeVisible();
    await assertCleanGeometry(page, `Calculator-Scientific (${tag})`);
    await page.screenshot({ path: `qa/artifacts/${tag}-Calculator.png` });

    // Unit Converter & NovaMenuSelect viewport containment
    await tabs.nth(0).click();
    await expect(page.locator('[data-qa="converter-output"]')).toBeVisible();
    await page.getByRole('button', { name: 'واحد مبدا' }).click();
    await page.waitForTimeout(220);
    await assertCleanGeometry(page, `Calculator-Converter-MenuOpen (${tag})`);
    expect(await assertTopMenuNotOccluded(page)).toBe(true);
  });

  test('Tallio-Grade NOVA Finance: Home, Staged Bank SMS Wizard, Add Expense (000 Calc), Dues, Groups & Analytics', async ({ page }, testInfo) => {
    const tag = testInfo.project.name;
    await page.getByRole('button', { name: 'منو' }).click();
    await page.locator('[data-qa-nav="FINANCE"]').click();
    await expect(page.locator('[data-qa="overlay"]')).toBeHidden({ timeout: 8_000 });
    await expect(page.locator('[data-qa-screen="FINANCE"]')).toBeVisible();

    // 1. Staged 3-Step Bank SMS Review Wizard from Home
    await page.locator('[data-qa="finance-open-sms-review"]').click();
    await page.getByRole('button', { name: 'خواندن پیامک‌های بانکی جدید گوشی' }).click();
    await expect(page.getByText(/پیامک جدید آماده بررسی/)).toBeVisible();
    await page.getByRole('button', { name: /ادامه با .* پیامک/ }).click();
    await expect(page.getByText(/پیامک 1 از/)).toBeVisible();
    await page.getByRole('button', { name: /ثبت .* هزینه/ }).click();
    await expect(page.getByText(/بلوبانک/).first()).toBeVisible();

    // 2. Floating + ثبت خرج with inline 000 calculator
    await page.locator('[data-qa="finance-floating-add"]').click();
    await page.getByRole('button', { name: 'ماشین حساب سریع' }).click();
    await page.getByRole('button', { name: '5', exact: true }).click();
    await page.getByRole('button', { name: '000', exact: true }).click();
    await page.getByRole('button', { name: /تایید و جایگذاری/ }).click();
    await page.getByPlaceholder(/بابتِ چه؟/).fill('کافه دنج');
    await page.getByRole('button', { name: 'ذخیره تراکنش' }).click();
    await expect(page.getByText('کافه دنج').first()).toBeVisible();

    const segTabs = page.locator('[data-qa="segmented-control"]').first().locator('.lg-tab');

    // 3. Dues tab (index 2 in RTL: خانه=3, سررسیدها=2, گروهها=1, تحلیل=0)
    await segTabs.nth(2).click();
    await page.getByRole('button', { name: 'افزودن سررسید' }).click();
    await page.getByRole('button', { name: 'وام و قسط' }).click();
    await page.getByPlaceholder('مبلغ هر پرداخت (تومان)').fill('250000');
    await page.getByRole('button', { name: 'ثبت سررسید' }).click();
    await expect(page.getByText('وام و قسط').first()).toBeVisible();
    await assertCleanGeometry(page, `Finance-Dues (${tag})`);

    // 4. Groups tab (index 1 in RTL)
    await segTabs.nth(1).click();
    await page.getByRole('button', { name: 'ساخت گروه جدید' }).click();
    await page.getByPlaceholder(/نام گروه/).fill('ناهار شرکت');
    await page.getByRole('button', { name: 'ایجاد گروه' }).click();
    await expect(page.getByText('ناهار شرکت').first()).toBeVisible();
    await assertCleanGeometry(page, `Finance-Groups (${tag})`);

    // 5. Analytics & Budget tab (index 0 in RTL)
    await segTabs.nth(0).click();
    await page.getByRole('button', { name: 'دسته اصلی' }).click();
    await assertCleanGeometry(page, `Finance-Analytics (${tag})`);
    await page.getByRole('button', { name: 'بودجه', exact: true }).click();
    await expect(page.getByText(/سهمیه روزانه/)).toBeVisible();
    await assertCleanGeometry(page, `Finance-Budget (${tag})`);

    // 6. Home Hero screenshot
    await segTabs.nth(3).click();
    await expect(page.locator('[data-qa="finance-hero-spend"]')).toBeVisible();
    await assertCleanGeometry(page, `Finance-Home (${tag})`);
    await page.screenshot({ path: `qa/artifacts/${tag}-Finance.png` });
  });

  test('Task editing works and Phone dialpad long-press + and clear', async ({ page }) => {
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
    await page.locator('[data-qa-nav="COMMS"]').click();
    await expect(page.locator('[data-qa="overlay"]')).toBeHidden({ timeout: 8_000 });

    const zeroBtn = page.getByRole('button', { name: '0', exact: true });
    await zeroBtn.dispatchEvent('pointerdown');
    await page.waitForTimeout(560);
    await zeroBtn.dispatchEvent('pointerup');
    await expect(page.locator('[data-qa="phone-dial-display"]')).toHaveText('+');

    const delBtn = page.getByRole('button', { name: 'پاک کردن رقم' });
    await delBtn.dispatchEvent('pointerdown');
    await page.waitForTimeout(860);
    await delBtn.dispatchEvent('pointerup');
    await expect(page.locator('[data-qa="phone-dial-display"]')).toHaveText('');
  });
});
