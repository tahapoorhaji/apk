import { useState } from 'react';
import { Button, Dialog, Input } from 'glisse';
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
    <Dialog
      open
      onOpenChange={(open) => {
        if (!open) onClose();
      }}
      title="انتقال به حالت انتظار"
      description={`«${task.title}» — تأخیر بیرونی به عنوان شکست یا کم‌کاری ثبت نمی‌شود و استریک تو حفظ می‌شود.`}
      actions={
        <>
          <Button variant="glass" onClick={onClose}>
            انصراف
          </Button>
          <Button variant="filled" onClick={handleSubmit}>
            تایید انتقال
          </Button>
        </>
      }
    >
      <div style={{ display: 'flex', flexDirection: 'column', gap: 10, marginTop: 8 }}>
        <Input
          size="md"
          placeholder="دلیل تاخیر (مثلاً: منتظر جواب مشتری)"
          value={reason}
          onValueChange={setReason}
        />
        <Input
          size="md"
          placeholder="منتظر چه کسی یا چه چیزی؟ (اختیاری)"
          value={waitingFor}
          onValueChange={setWaitingFor}
        />
      </div>
    </Dialog>
  );
}
