import { useReducedMotion } from 'motion/react';

export const motionPresets = {
  iosSpring: { type: 'spring' as const, stiffness: 380, damping: 32, mass: 0.9 },
  iosSnappy: { type: 'spring' as const, stiffness: 460, damping: 34, mass: 0.75 },
  iosSmooth: { type: 'spring' as const, stiffness: 280, damping: 30, mass: 1.0 },
  iosBouncy: { type: 'spring' as const, stiffness: 420, damping: 24, mass: 0.8 },
  iosInteractive: { type: 'spring' as const, stiffness: 500, damping: 30, mass: 0.7 },
  iosSheet: { type: 'spring' as const, stiffness: 380, damping: 34, mass: 0.9 },
  iosNavigation: { type: 'spring' as const, stiffness: 420, damping: 38, mass: 0.85 },
  iosMicrointeraction: { type: 'spring' as const, stiffness: 550, damping: 32, mass: 0.6 },
} as const;

export function useMotionPolicy() {
  const prefersReduced = useReducedMotion();
  return {
    reduced: Boolean(prefersReduced),
    pageTransition: prefersReduced ? { duration: 0.01 } : motionPresets.iosNavigation,
    sheetTransition: prefersReduced ? { duration: 0.01 } : motionPresets.iosSheet,
    snappyTransition: prefersReduced ? { duration: 0.01 } : motionPresets.iosSnappy,
  };
}
