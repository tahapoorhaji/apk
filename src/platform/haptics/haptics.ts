import { Capacitor } from '@capacitor/core';
import { Haptics, ImpactStyle, NotificationType } from '@capacitor/haptics';
import { getUserSettings } from '../settings/userSettings';

const canHaptic = () => Capacitor.isNativePlatform() && getUserSettings().hapticsEnabled;

export const haptics = {
  async light(): Promise<void> {
    if (!canHaptic()) return;
    try {
      await Haptics.impact({ style: ImpactStyle.Light });
    } catch {
      // Ignore on unsupported devices
    }
  },

  async success(): Promise<void> {
    if (!canHaptic()) return;
    try {
      await Haptics.notification({ type: NotificationType.Success });
    } catch {
      // Ignore on unsupported devices
    }
  },

  async warning(): Promise<void> {
    if (!canHaptic()) return;
    try {
      await Haptics.notification({ type: NotificationType.Warning });
    } catch {
      // Ignore on unsupported devices
    }
  },
};