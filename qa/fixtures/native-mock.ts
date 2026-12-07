import type { Page } from '@playwright/test';

export async function installNovaMocks(page: Page): Promise<void> {
  await page.addInitScript(() => {
    try {
      window.localStorage.setItem(
        'nova_local_contacts_v1',
        JSON.stringify([
          { name: 'آرش کمانگر', number: '09121001122' },
          { name: 'آیدا بهرامی', number: '09122002233' },
          { name: 'بهنام صفوی', number: '09123003344' },
          { name: 'تارا شریفی', number: '09124004455' },
          { name: 'دکتر محمدحسین رضایینژاد تبریزی', number: '09125556677' },
          { name: 'سارا حسینی', number: '09126006677' },
          { name: 'سهراب سپهری', number: '09127007788' },
          { name: 'علی محمدی', number: '09351112233' },
          { name: 'متین رضایی', number: '09123456789' },
          { name: 'مریم کریمی', number: '09129876543' },
          { name: 'مهدی طارمی', number: '09128008899' },
          { name: 'نگین کاظمی', number: '09129009900' },
          { name: 'نیما یوشیج', number: '09131001122' },
          { name: 'هستی فرهادی', number: '09132002233' },
          { name: 'Matin Developer Support Line', number: '+989123456780' },
        ])
      );

      window.localStorage.setItem(
        'nova_sent_messages_v1',
        JSON.stringify([
          {
            id: 'msg-1',
            recipient: 'دکتر محمدحسین رضایینژاد تبریزی',
            channelLabel: 'تلگرام',
            body: 'سلام وقت بخیر، گزارش کامل پروژه NOVA OS v14.5 آماده ارسال است.',
            sentAt: Date.now() - 120_000,
          },
          {
            id: 'msg-2',
            recipient: 'متین رضایی',
            channelLabel: 'پیامک',
            body: 'الان می‌رسم، لطفاً هماهنگ کن.',
            sentAt: Date.now() - 60_000,
          },
        ])
      );
    } catch {
      // Ignore
    }
  });
}
