export type NovaAppletId =
  | 'sms_chat'
  | 'calendar'
  | 'calculator'
  | 'music'
  | 'cafe_bazaar'
  | 'finance'
  | 'vpn'
  | 'browser'
  | 'transit'
  | 'mail'
  | 'pro_ai';

export const ENTITLEMENTS_DEV_UNLOCK_ALL =
  import.meta.env.VITE_DEV_UNLOCK_ALL !== 'false';

const FREE_CORE_APPLETS = new Set<NovaAppletId>([
  'sms_chat',
  'calendar',
  'calculator',
  'music',
  'cafe_bazaar',
]);

export interface EntitlementTokenPayload {
  sub: string;
  tier: 'free' | 'pro';
  applets: NovaAppletId[];
  exp: number;
}

const STORAGE_KEY = 'nova_entitlement_payload_v1';

export function getActiveEntitlementPayload(): EntitlementTokenPayload | null {
  if (typeof window === 'undefined') return null;
  try {
    const raw = window.localStorage.getItem(STORAGE_KEY);
    if (!raw) return null;
    const parsed = JSON.parse(raw) as EntitlementTokenPayload;
    if (parsed.exp && parsed.exp < Date.now()) return null;
    return parsed;
  } catch {
    return null;
  }
}

export function hasAppletEntitlement(appletId: NovaAppletId): boolean {
  if (ENTITLEMENTS_DEV_UNLOCK_ALL) return true;
  if (FREE_CORE_APPLETS.has(appletId)) return true;
  const payload = getActiveEntitlementPayload();
  if (!payload) return false;
  if (payload.tier === 'pro') return true;
  return Array.isArray(payload.applets) && payload.applets.includes(appletId);
}
