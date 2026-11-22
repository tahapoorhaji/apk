import type { NovaEventMap, NovaEventName } from './EventTypes';

type Handler<T> = (payload: T) => void;

class EventBus {
  private listeners = new Map<NovaEventName, Set<Handler<unknown>>>();

  on<K extends NovaEventName>(event: K, handler: Handler<NovaEventMap[K]>): () => void {
    if (!this.listeners.has(event)) {
      this.listeners.set(event, new Set());
    }
    this.listeners.get(event)!.add(handler as Handler<unknown>);
    return () => this.off(event, handler);
  }

  off<K extends NovaEventName>(event: K, handler: Handler<NovaEventMap[K]>): void {
    this.listeners.get(event)?.delete(handler as Handler<unknown>);
  }

  emit<K extends NovaEventName>(event: K, payload: NovaEventMap[K]): void {
    this.listeners.get(event)?.forEach((handler) => {
      try {
        handler(payload);
      } catch (err) {
        console.error(`[EventBus] Error in handler for ${event}:`, err);
      }
    });
  }
}

export const eventBus = new EventBus();