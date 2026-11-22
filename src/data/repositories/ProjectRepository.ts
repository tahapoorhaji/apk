import type { Project } from '../../domain/entities/Project';
import { dbConnection } from '../database/connection';

function rowToProject(row: Record<string, unknown>): Project {
  return {
    id: String(row.id),
    title: String(row.title),
    description: row.description ? String(row.description) : undefined,
    color: String(row.color ?? '#10b981'),
    status: (row.status as Project['status']) ?? 'ACTIVE',
    createdAt: String(row.created_at),
    updatedAt: String(row.updated_at),
  };
}

export class ProjectRepository {
  async getAll(): Promise<Project[]> {
    if (dbConnection.isNative) {
      const db = dbConnection.getNativeDb();
      const res = await db.query(`SELECT * FROM projects ORDER BY created_at DESC;`);
      return (res.values ?? []).map(rowToProject);
    }

    const idb = dbConnection.getWebDb();
    return new Promise((resolve, reject) => {
      const tx = idb.transaction('projects', 'readonly');
      const req = tx.objectStore('projects').getAll();
      req.onsuccess = () => {
        const items = (req.result as Project[]).sort((a, b) =>
          b.createdAt.localeCompare(a.createdAt)
        );
        resolve(items);
      };
      req.onerror = () => reject(req.error);
    });
  }

  async save(project: Project): Promise<void> {
    if (dbConnection.isNative) {
      const db = dbConnection.getNativeDb();
      await db.run(
        `INSERT OR REPLACE INTO projects (id, title, description, color, status, created_at, updated_at)
         VALUES (?, ?, ?, ?, ?, ?, ?);`,
        [
          project.id,
          project.title,
          project.description ?? null,
          project.color,
          project.status,
          project.createdAt,
          project.updatedAt,
        ]
      );
      return;
    }

    const idb = dbConnection.getWebDb();
    return new Promise((resolve, reject) => {
      const tx = idb.transaction('projects', 'readwrite');
      tx.objectStore('projects').put(project);
      tx.oncomplete = () => resolve();
      tx.onerror = () => reject(tx.error);
    });
  }

  async delete(id: string): Promise<void> {
    if (dbConnection.isNative) {
      const db = dbConnection.getNativeDb();
      await db.run(`DELETE FROM projects WHERE id = ?;`, [id]);
      return;
    }

    const idb = dbConnection.getWebDb();
    return new Promise((resolve, reject) => {
      const tx = idb.transaction('projects', 'readwrite');
      tx.objectStore('projects').delete(id);
      tx.oncomplete = () => resolve();
      tx.onerror = () => reject(tx.error);
    });
  }
}

export const projectRepository = new ProjectRepository();