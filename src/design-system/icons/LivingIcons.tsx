import React from 'react';
import { motion } from 'motion/react';
import { Bell, Bluetooth, Check, Flashlight, Plane, Send, Trash2, Wifi } from 'lucide-react';
import { islandSpring, snappySpring } from '../motion';

interface LivingIconProps {
  active?: boolean;
  size?: number;
  className?: string;
}

export const LivingAirplaneIcon: React.FC<LivingIconProps> = ({ active = false, size = 18, className }) => (
  <motion.span
    className={className}
    style={{ display: 'inline-flex', alignItems: 'center', justifyContent: 'center' }}
    animate={active ? { x: [0, 3, 1], y: [0, -3, -1], rotate: -12, scale: 1.08 } : { x: 0, y: 0, rotate: 0, scale: 1 }}
    transition={islandSpring}
  >
    <Plane size={size} strokeWidth={1.6} />
  </motion.span>
);

export const LivingWifiIcon: React.FC<LivingIconProps> = ({ active = true, size = 18, className }) => (
  <motion.span
    className={className}
    style={{ display: 'inline-flex', alignItems: 'center', justifyContent: 'center' }}
    animate={active ? { scale: [1, 1.12, 1], opacity: 1 } : { scale: 0.92, opacity: 0.55 }}
    transition={snappySpring}
  >
    <Wifi size={size} strokeWidth={1.6} />
  </motion.span>
);

export const LivingBluetoothIcon: React.FC<LivingIconProps> = ({ active = true, size = 18, className }) => (
  <motion.span
    className={className}
    style={{ display: 'inline-flex', alignItems: 'center', justifyContent: 'center' }}
    animate={active ? { scale: [1, 1.15, 1], rotate: [0, -8, 0] } : { scale: 0.92, opacity: 0.6 }}
    transition={islandSpring}
  >
    <Bluetooth size={size} strokeWidth={1.6} />
  </motion.span>
);

export const LivingFlashlightIcon: React.FC<LivingIconProps> = ({ active = false, size = 18, className }) => (
  <motion.span
    className={className}
    style={{
      display: 'inline-flex',
      alignItems: 'center',
      justifyContent: 'center',
      filter: active ? 'drop-shadow(0 0 8px rgba(250, 204, 21, 0.85))' : 'none',
    }}
    animate={active ? { scale: 1.15, rotate: -8 } : { scale: 1, rotate: 0 }}
    transition={islandSpring}
  >
    <Flashlight size={size} strokeWidth={1.6} />
  </motion.span>
);

export const LivingBellIcon: React.FC<LivingIconProps> = ({ active = false, size = 18, className }) => (
  <motion.span
    className={className}
    style={{ display: 'inline-flex', alignItems: 'center', justifyContent: 'center', transformOrigin: 'top center' }}
    animate={active ? { rotate: [0, 14, -12, 8, -4, 0] } : { rotate: 0 }}
    transition={{ duration: 0.48 }}
  >
    <Bell size={size} strokeWidth={1.6} />
  </motion.span>
);

export const LivingTrashIcon: React.FC<LivingIconProps> = ({ active = false, size = 16, className }) => (
  <motion.span
    className={className}
    style={{ display: 'inline-flex', alignItems: 'center', justifyContent: 'center' }}
    whileTap={{ scale: 0.88, rotate: -10 }}
    animate={active ? { rotate: [-6, 6, 0], scale: 1.08 } : { rotate: 0, scale: 1 }}
    transition={snappySpring}
  >
    <Trash2 size={size} strokeWidth={1.5} />
  </motion.span>
);

export const LivingSendIcon: React.FC<LivingIconProps> = ({ active = false, size = 16, className }) => (
  <motion.span
    className={className}
    style={{ display: 'inline-flex', alignItems: 'center', justifyContent: 'center' }}
    whileTap={{ x: -3, y: -2, scale: 0.92 }}
    animate={active ? { x: [-2, 0], scale: [1.12, 1] } : { x: 0, scale: 1 }}
    transition={snappySpring}
  >
    <Send size={size} strokeWidth={1.5} className="rtl-mirror" />
  </motion.span>
);

export const LivingCheckBurst: React.FC<LivingIconProps> = ({ active = false, size = 16, className }) => (
  <motion.span
    className={className}
    style={{ display: 'inline-flex', alignItems: 'center', justifyContent: 'center' }}
    animate={active ? { scale: [0.7, 1.25, 1] } : { scale: 1 }}
    transition={islandSpring}
  >
    <Check size={size} strokeWidth={2.2} />
  </motion.span>
);
