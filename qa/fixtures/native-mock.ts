import type { Page } from '@playwright/test';

export async function installNovaMocks(page: Page): Promise<void> {
  await page.addInitScript(() => {
    try {
      window.localStorage.setItem(
        'nova_local_contacts_v1',
        JSON.stringify([
          { name: 'متین رضایی', number: '09123456789' },
          { name: 'مریم کریمی', number: '09129876543' },
          { name: 'علی محمدی', number: '09351112233' },
        ])
      );
    } catch {
      // Ignore
    }
  });
}
