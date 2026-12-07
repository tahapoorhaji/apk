import { useRef, useState } from 'react';
import { Glass } from 'glisse';
import { AlertTriangle } from 'lucide-react';
import type { Task } from '../../../domain/entities/Task';
import { hapticService } from '../../../platform/haptics/hapticService';

export interface TimelineBlock {
  task: Task;
  startMin: number;
  endMin: number;
}

export interface PositionedBlock extends TimelineBlock {
  col: number;
  cols: number;
  hasConflict: boolean;
}

const HOUR_HEIGHT = 64;
const MIN_PER_DAY = 24 * 60;

export function layoutOverlappingBlocks(blocks: TimelineBlock[]): PositionedBlock[] {
  if (blocks.length === 0) return [];
  const sorted = [...blocks].sort((a, b) => a.startMin - b.startMin || a.endMin - b.endMin);

  // Build connected overlap clusters
  const clusters: TimelineBlock[][] = [];
  let currentCluster: TimelineBlock[] = [];
  let clusterMaxEnd = -1;

  for (const b of sorted) {
    if (currentCluster.length === 0 || b.startMin < clusterMaxEnd) {
      currentCluster.push(b);
      clusterMaxEnd = Math.max(clusterMaxEnd, b.endMin);
    } else {
      clusters.push(currentCluster);
      currentCluster = [b];
      clusterMaxEnd = b.endMin;
    }
  }
  if (currentCluster.length > 0) clusters.push(currentCluster);

  const result: PositionedBlock[] = [];
  for (const cluster of clusters) {
    const colEnds: number[] = [];
    const assigned: Array<{ block: TimelineBlock; col: number }> = [];

    for (const b of cluster) {
      let placed = false;
      for (let c = 0; c < colEnds.length; c++) {
        if (colEnds[c] <= b.startMin) {
          colEnds[c] = b.endMin;
          assigned.push({ block: b, col: c });
          placed = true;
          break;
        }
      }
      if (!placed) {
        assigned.push({ block: b, col: colEnds.length });
        colEnds.push(b.endMin);
      }
    }

    const totalCols = Math.max(1, colEnds.length);
    for (const item of assigned) {
      result.push({
        ...item.block,
        col: item.col,
        cols: totalCols,
        hasConflict: totalCols > 1,
      });
    }
  }
  return result;
}

function snap15(mins: number): number {
  return Math.max(0, Math.min(MIN_PER_DAY - 15, Math.round(mins / 15) * 15));
}

function formatClock(mins: number): string {
  const h = Math.floor(mins / 60);
  const m = mins % 60;
  return `${String(h).padStart(2, '0')}:${String(m).padStart(2, '0')}`;
}

interface JalaliDayTimelineProps {
  blocks: TimelineBlock[];
  onSelectTask: (task: Task) => void;
  onRescheduleBlock: (taskId: string, startMin: number, endMin: number) => void;
}

export function JalaliDayTimeline({
  blocks,
  onSelectTask,
  onRescheduleBlock,
}: JalaliDayTimelineProps) {
  const positioned = layoutOverlappingBlocks(blocks);
  const now = new Date();
  const nowMins = now.getHours() * 60 + now.getMinutes();
  const nowTop = (nowMins / 60) * HOUR_HEIGHT;

  const [dragPreview, setDragPreview] = useState<{
    taskId: string;
    startMin: number;
    endMin: number;
  } | null>(null);

  const dragRef = useRef<{
    taskId: string;
    mode: 'move' | 'resize';
    startY: number;
    origStart: number;
    origEnd: number;
    lastSnap: number;
  } | null>(null);

  return (
    <div
      data-qa="jalali-day-timeline"
      style={{
        position: 'relative',
        height: 24 * HOUR_HEIGHT,
        width: '100%',
        borderRadius: 20,
        background: 'rgba(255,255,255,0.03)',
        border: '1px solid var(--border-subtle)',
        overflow: 'hidden',
        userSelect: 'none',
      }}
      onPointerMove={(e) => {
        const d = dragRef.current;
        if (!d) return;
        const deltaMins = ((e.clientY - d.startY) / HOUR_HEIGHT) * 60;
        if (d.mode === 'move') {
          const dur = d.origEnd - d.origStart;
          const nextStart = snap15(d.origStart + deltaMins);
          const clampedStart = Math.min(MIN_PER_DAY - dur, nextStart);
          if (clampedStart !== d.lastSnap) {
            d.lastSnap = clampedStart;
            hapticService.trigger('selection');
          }
          setDragPreview({ taskId: d.taskId, startMin: clampedStart, endMin: clampedStart + dur });
        } else {
          const nextEnd = Math.max(d.origStart + 15, Math.min(MIN_PER_DAY, snap15(d.origEnd + deltaMins)));
          if (nextEnd !== d.lastSnap) {
            d.lastSnap = nextEnd;
            hapticService.trigger('selection');
          }
          setDragPreview({ taskId: d.taskId, startMin: d.origStart, endMin: nextEnd });
        }
      }}
      onPointerUp={() => {
        const d = dragRef.current;
        dragRef.current = null;
        if (d && dragPreview && dragPreview.taskId === d.taskId) {
          onRescheduleBlock(d.taskId, dragPreview.startMin, dragPreview.endMin);
        }
        setDragPreview(null);
      }}
    >
      {/* 24-hour grid */}
      {Array.from({ length: 24 }, (_, hr) => (
        <div
          key={hr}
          style={{
            position: 'absolute',
            top: hr * HOUR_HEIGHT,
            left: 0,
            right: 0,
            height: HOUR_HEIGHT,
            borderTop: '1px solid rgba(255,255,255,0.06)',
            display: 'flex',
            alignItems: 'flex-start',
            pointerEvents: 'none',
          }}
        >
          <span
            style={{
              width: 48,
              paddingInlineStart: 8,
              paddingTop: 2,
              fontSize: '0.7rem',
              color: 'var(--text-muted)',
              fontVariantNumeric: 'tabular-nums',
              direction: 'ltr',
            }}
          >
            {String(hr).padStart(2, '0')}:00
          </span>
        </div>
      ))}

      {/* Live current-time indicator line */}
      <div
        style={{
          position: 'absolute',
          top: nowTop,
          left: 48,
          right: 6,
          height: 2,
          background: '#EF4444',
          boxShadow: '0 0 10px rgba(239, 68, 68, 0.85)',
          zIndex: 5,
          pointerEvents: 'none',
        }}
      />

      {/* Event blocks */}
      <div style={{ position: 'absolute', top: 0, bottom: 0, insetInlineStart: 52, insetInlineEnd: 8 }}>
        {positioned.map((b) => {
          const preview = dragPreview?.taskId === b.task.id ? dragPreview : null;
          const sMin = preview ? preview.startMin : b.startMin;
          const eMin = preview ? preview.endMin : b.endMin;
          const top = (sMin / 60) * HOUR_HEIGHT;
          const height = Math.max(28, ((eMin - sMin) / 60) * HOUR_HEIGHT);
          const colWidthPct = 100 / b.cols;
          const startPct = b.col * colWidthPct;

          return (
            <div
              key={b.task.id}
              data-qa="timeline-block"
              style={{
                position: 'absolute',
                top,
                height,
                insetInlineStart: `${startPct}%`,
                width: `calc(${colWidthPct}% - 4px)`,
                zIndex: preview ? 15 : 8,
                touchAction: 'none',
              }}
              onPointerDown={(e) => {
                dragRef.current = {
                  taskId: b.task.id,
                  mode: 'move',
                  startY: e.clientY,
                  origStart: b.startMin,
                  origEnd: b.endMin,
                  lastSnap: b.startMin,
                };
              }}
              onClick={() => {
                if (!dragPreview) onSelectTask(b.task);
              }}
            >
              <Glass
                variant="regular"
                tint={b.hasConflict ? 'rgba(245, 158, 11, 0.34)' : 'rgba(16, 185, 129, 0.28)'}
                style={{
                  height: '100%',
                  borderRadius: 12,
                  padding: '4px 8px',
                  display: 'flex',
                  flexDirection: 'column',
                  justifyContent: 'space-between',
                  overflow: 'hidden',
                  cursor: 'pointer',
                  boxSizing: 'border-box',
                }}
              >
                <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 4, minWidth: 0 }}>
                  <span style={{ fontWeight: 700, fontSize: '0.76rem', overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>
                    {b.task.title}
                  </span>
                  {b.hasConflict && <AlertTriangle size={12} color="#FBBF24" style={{ flexShrink: 0 }} />}
                </div>
                <span style={{ fontSize: '0.66rem', color: 'var(--text-secondary)', direction: 'ltr', textAlign: 'right' }}>
                  {formatClock(sMin)}–{formatClock(eMin)}
                </span>
              </Glass>

              {/* Bottom 15-min snap resize handle */}
              <div
                aria-label="تغییر مدت زمان"
                onPointerDown={(e) => {
                  e.stopPropagation();
                  dragRef.current = {
                    taskId: b.task.id,
                    mode: 'resize',
                    startY: e.clientY,
                    origStart: b.startMin,
                    origEnd: b.endMin,
                    lastSnap: b.endMin,
                  };
                }}
                style={{
                  position: 'absolute',
                  bottom: 0,
                  left: 8,
                  right: 8,
                  height: 8,
                  cursor: 'ns-resize',
                }}
              />
            </div>
          );
        })}
      </div>
    </div>
  );
}
