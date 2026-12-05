import { haptics } from './haptics';

export type HapticSemantic = 'selection' | 'light' | 'medium' | 'success' | 'warning';

export const hapticService = {
  trigger(kind: HapticSemantic): void {
    switch (kind) {
      case 'selection':
      case 'light':
      case 'medium':
        void haptics.light();
        break;
      case 'success':
        void haptics.success();
        break;
      case 'warning':
        void haptics.warning();
        break;
    }
  },
};
