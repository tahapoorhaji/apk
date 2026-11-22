import { dbConnection } from '../data/database/connection';
import { eventBus } from '../core/events/EventBus';
import { nowUtcIso } from '../core/utils/date';

export async function bootstrapNova(): Promise<void> {
  await dbConnection.init();
  eventBus.emit('APP_READY', { timestamp: nowUtcIso() });
}