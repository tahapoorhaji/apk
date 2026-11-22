import { Capacitor } from '@capacitor/core';
import {
  CapacitorSQLite,
  SQLiteConnection,
  type SQLiteDBConnection,
} from '@capacitor-community/sqlite';
import { MIGRATIONS } from './migrations';
import { nowUtcIso } from '../../core/utils/date';

const DB_NAME = 'nova_life_os';
const IDB_NAME = 'nova_life_os_web_dev';
const IDB_VERSION = 1;

class DatabaseConnection {
  private sqliteDb: SQLiteDBConnection | null = null;
  private idb: IDBDatabase | null = null;
  private initialized = false;

  get isNative(): boolean {
    return Capacitor.isNativePlatform();
  }

  async init(): Promise<void> {
    if (this.initialized) return;

    if (this.isNative) {
      const sqlite = new SQLiteConnection(CapacitorSQLite);
      const ret = await sqlite.checkConnectionsConsistency();
      const isConn = (await sqlite.isConnection(DB_NAME, false)).result;

      this.sqliteDb =
        ret.result && isConn
          ? await sqlite.retrieveConnection(DB_NAME, false)
          : await sqlite.createConnection(DB_NAME, false, 'no-encryption', 1, false);

      await this.sqliteDb.open();
      await this.runNativeMigrations(this.sqliteDb);
    } else {
      this.idb = await this.openIndexedDB();
    }

    this.initialized = true;
  }

  private async runNativeMigrations(db: SQLiteDBConnection): Promise<void> {
    await db.execute(
      `CREATE TABLE IF NOT EXISTS schema_migrations (version INTEGER PRIMARY KEY, applied_at TEXT NOT NULL);`
    );
    const res = await db.query(`SELECT version FROM schema_migrations;`);
    const applied = new Set<number>(
      (res.values ?? []).map((row) => Number(row.version))
    );

    for (const migration of MIGRATIONS) {
      if (applied.has(migration.version)) continue;
      for (const stmt of migration.statements) {
        await db.execute(stmt);
      }
      await db.run(
        `INSERT INTO schema_migrations (version, applied_at) VALUES (?, ?);`,
        [migration.version, nowUtcIso()]
      );
    }
  }

  private openIndexedDB(): Promise<IDBDatabase> {
    return new Promise((resolve, reject) => {
      const req = indexedDB.open(IDB_NAME, IDB_VERSION);
      req.onupgradeneeded = () => {
        const db = req.result;
        if (!db.objectStoreNames.contains('tasks')) {
          db.createObjectStore('tasks', { keyPath: 'id' });
        }
        if (!db.objectStoreNames.contains('projects')) {
          db.createObjectStore('projects', { keyPath: 'id' });
        }
        if (!db.objectStoreNames.contains('categories')) {
          db.createObjectStore('categories', { keyPath: 'id' });
        }
        if (!db.objectStoreNames.contains('task_history')) {
          db.createObjectStore('task_history', { keyPath: 'id' });
        }
      };
      req.onsuccess = () => resolve(req.result);
      req.onerror = () => reject(req.error);
    });
  }

  getNativeDb(): SQLiteDBConnection {
    if (!this.sqliteDb) throw new Error('Native SQLite database is not initialized.');
    return this.sqliteDb;
  }

  getWebDb(): IDBDatabase {
    if (!this.idb) throw new Error('Web IndexedDB is not initialized.');
    return this.idb;
  }
}

export const dbConnection = new DatabaseConnection();