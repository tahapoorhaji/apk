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
            body: 'سلام وقت بخیر، گزارش کامل پروژه NOVA OS v15.0 آماده ارسال است.',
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

      window.localStorage.setItem(
        'nova_mock_sms_threads_v1',
        JSON.stringify([
          {
            threadId: 'th-1',
            address: '09123456789',
            displayName: 'متین رضایی',
            snippet: 'سلام، جلسه ساعت ۱۰ صبح تقویم ثبت شد؟',
            date: Date.now() - 300_000,
            unread: true,
            subscriptionId: 1,
            channel: 'nova',
          },
          {
            threadId: 'th-2',
            address: '+989120001122',
            displayName: '+989120001122',
            snippet: 'ابلاغیه جدید ثنا: برای مشاهده وارد https://adliran.xyz شوید',
            date: Date.now() - 900_000,
            unread: true,
            subscriptionId: 1,
            channel: 'sms',
          },
        ])
      );

      window.localStorage.setItem(
        'nova_mock_sms_messages_v1',
        JSON.stringify({
          'th-1': [
            {
              id: 'm1',
              address: '09123456789',
              body: 'سلام، جلسه ساعت ۱۰ صبح تقویم ثبت شد؟',
              date: Date.now() - 300_000,
              outgoing: false,
              subscriptionId: 1,
              channel: 'nova',
            },
            {
              id: 'm2',
              address: '09123456789',
              body: 'بله، ثبت شد.',
              date: Date.now() - 180_000,
              outgoing: true,
              subscriptionId: 1,
              channel: 'nova',
            },
          ],
          'th-2': [
            {
              id: 'm3',
              address: '+989120001122',
              body: 'ابلاغیه جدید ثنا: برای مشاهده وارد https://adliran.xyz شوید',
              date: Date.now() - 900_000,
              outgoing: false,
              subscriptionId: 1,
              channel: 'sms',
            },
          ],
        })
      );
    } catch {
      // Ignore
    }
  });
}
