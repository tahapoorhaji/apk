import type { Page } from '@playwright/test';

export async function installNovaMocks(page: Page): Promise<void> {
  await page.addInitScript(() => {
    try {
      const now = Date.now();
      const dayMs = 86_400_000;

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
        'nova_mock_sims_v1',
        JSON.stringify([
          { subId: 1, subscriptionId: 1, slotIndex: 1, displayLabel: 'SIM 1', displayName: 'SIM 1', carrierName: 'همراه اول' },
          { subId: 2, subscriptionId: 2, slotIndex: 2, displayLabel: 'SIM 2', displayName: 'SIM 2', carrierName: 'ایرانسل' },
        ])
      );

      window.localStorage.setItem(
        'nova_mock_sms_threads_v1',
        JSON.stringify([
          {
            threadId: 'th-1',
            address: '09123456789',
            displayName: 'متین رضایی',
            snippet: 'کد تایید شما: 482915',
            date: now - 120_000,
            unread: true,
            unreadCount: 2,
            subId: 1,
            subscriptionId: 1,
            channel: 'sms',
          },
          {
            threadId: 'th-2',
            address: '+989120001122',
            displayName: '+989120001122',
            snippet: 'ابلاغیه جدید ثنا: برای مشاهده وارد https://adliran.xyz شوید',
            date: now - 900_000,
            unread: true,
            unreadCount: 1,
            subId: 2,
            subscriptionId: 2,
            channel: 'sms',
          },
          {
            threadId: 'th-bank-mellat',
            address: 'BankMellat',
            displayName: 'بانک ملت',
            snippet: 'برداشت ۲۵۰,۰۰۰ تومان کافه · مانده ۴,۷۵۰,۰۰۰ تومان',
            date: now - 3_600_000,
            unread: false,
            subId: 1,
            subscriptionId: 1,
            channel: 'sms',
          },
          {
            threadId: 'th-bank-blu',
            address: 'BluBank',
            displayName: 'بلوبانک',
            snippet: 'واریز ۵,۰۰۰,۰۰۰ تومان · کارت ۶۲۱۹۸۶۱۸ · مانده ۱۲,۵۰۰,۰۰۰ تومان',
            date: now - dayMs,
            unread: false,
            subId: 1,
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
              id: 'm0',
              address: '09123456789',
              body: 'دیروز قرار جلسه رو هماهنگ کردیم',
              date: now - dayMs - 3600_000,
              type: 1,
              outgoing: false,
              subId: 1,
              subscriptionId: 1,
              channel: 'sms',
            },
            {
              id: 'm1',
              address: '09123456789',
              body: 'عالیه، امروز ساعت ۱۰ آماده باش',
              date: now - 600_000,
              type: 2,
              status: 0,
              outgoing: true,
              subId: 1,
              subscriptionId: 1,
              channel: 'sms',
            },
            {
              id: 'm2',
              address: '09123456789',
              body: 'کد تایید شما: 482915',
              date: now - 120_000,
              type: 1,
              outgoing: false,
              subId: 1,
              subscriptionId: 1,
              channel: 'sms',
            },
          ],
          'th-2': [
            {
              id: 'm3',
              address: '+989120001122',
              body: 'ابلاغیه جدید ثنا: برای مشاهده وارد https://adliran.xyz شوید',
              date: now - 900_000,
              type: 1,
              outgoing: false,
              subId: 2,
              subscriptionId: 2,
              channel: 'sms',
            },
          ],
          'th-bank-mellat': [
            {
              id: 'mb1',
              address: 'BankMellat',
              body: 'بانک ملت برداشت: 250,000 تومان کافه مانده: 4,750,000 تومان',
              date: now - 3_600_000,
              type: 1,
              outgoing: false,
              subId: 1,
              subscriptionId: 1,
              channel: 'sms',
            },
            {
              id: 'mb-otp',
              address: 'BankMellat',
              body: 'بانک ملت رمز پویا: 749201 مبلغ 1,200,000 ریال',
              date: now - 3_500_000,
              type: 1,
              outgoing: false,
              subId: 1,
              subscriptionId: 1,
              channel: 'sms',
            },
          ],
          'th-bank-blu': [
            {
              id: 'mb2',
              address: 'BluBank',
              body: 'بلوبانک 62198618 واریز 5,000,000 تومان مانده 12,500,000 تومان',
              date: now - dayMs,
              type: 1,
              outgoing: false,
              subId: 1,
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
