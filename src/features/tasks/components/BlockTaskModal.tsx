import { useState } from 'react';
import { motion } from 'motion/react';
import { Shield, X } from 'lucide-react';
import type { Task } from '../../../domain/entities/Task';

interface BlockTaskModalProps {
  task: Task;
  onClose: () => void;
  onConfirm: (reason: string, waitingFor: string) => void;
}

export function BlockTaskModal({ task, onClose, onConfirm }: BlockTaskModalProps) {
  const [reason, setReason] = useState('');
  const [waitingFor, setWaitingFor] = useState('');

  const handleSubmit = () => {
    onConfirm(reason.trim() || 'در انتظار شرایط مناسب', waitingFor.trim());
  };

  return (
    <div className="modal-overlay" onClick={onClose}>
      <motion.div
        initial={{ opacity: 0, scale: 0.94, y: 12 }}
        animate={{ opacity: 1, scale: 1, y: 0 }}
        className="modal-card"
        onClick={(e) => e.stopPropagation()}
      >
        <div className="modal-header">
          <span className="modal-title">انتقال به حالت انتظار</span>
          <button className="icon-btn" onClick={onClose}>
            <X size={16} />
          </button>
        </div>

        <div style={{ fontSize: '0.88rem', color: 'var(--text-secondary)' }}>
          تسک: <strong style={{ color: 'var(--text-primary)' }}>{task.title}</strong>
        </div>

        <div className="modal-note">
          <Shield size={15} />
          <span>تأخیر بیرونی به عنوان شکست یا کم‌کاری ثبت نمی‌شود.</span>
        </div>

        <input
          className="modal-field"
          placeholder="دلیل (مثلاً: طرف در دسترس نبود، وابسته به کار دیگر)"
          value={reason}
          onChange={(e) => setReason(e.target.value)}
        />

        <input
          className="modal-field"
          placeholder="منتظر چه کسی یا چه چیزی؟ (اختیاری)"
          value={waitingFor}
          onChange={(e) => setWaitingFor(e.target.value)}
        />

        <div className="modal-footer">
          <button className="btn-ghost" onClick={onClose}>
            انصراف
          </button>
          <button className="btn-gold-outline" onClick={handleSubmit}>
            ثبت در انتظار
          </button>
        </div>
      </motion.div>
    </div>
  );
}