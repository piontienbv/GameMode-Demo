from __future__ import annotations

import sqlite3
import threading
from dataclasses import dataclass
from pathlib import Path


@dataclass(frozen=True, slots=True)
class Session:
    id: str
    public_key: str
    client_ip: str
    game_package_name: str
    node_id: str
    created_at_ms: int
    expires_at_ms: int
    revoked_at_ms: int | None

    @property
    def active(self) -> bool:
        return self.revoked_at_ms is None


class SessionStore:
    def __init__(self, path: Path):
        path.parent.mkdir(parents=True, exist_ok=True)
        self._connection = sqlite3.connect(path, check_same_thread=False, isolation_level=None)
        self._connection.row_factory = sqlite3.Row
        self._lock = threading.RLock()
        with self._connection:
            self._connection.execute("PRAGMA journal_mode=WAL")
            self._connection.execute("PRAGMA foreign_keys=ON")
            self._connection.execute(
                """
                CREATE TABLE IF NOT EXISTS sessions (
                    id TEXT PRIMARY KEY,
                    public_key TEXT NOT NULL,
                    client_ip TEXT NOT NULL,
                    game_package_name TEXT NOT NULL,
                    node_id TEXT NOT NULL,
                    created_at_ms INTEGER NOT NULL,
                    expires_at_ms INTEGER NOT NULL,
                    revoked_at_ms INTEGER
                )
                """
            )
            self._connection.execute(
                "CREATE INDEX IF NOT EXISTS sessions_active_idx "
                "ON sessions(expires_at_ms, revoked_at_ms)"
            )

    def close(self) -> None:
        with self._lock:
            self._connection.close()

    def active(self, now_ms: int) -> list[Session]:
        return self._query(
            "SELECT * FROM sessions WHERE revoked_at_ms IS NULL AND expires_at_ms > ?",
            (now_ms,),
        )

    def get(self, session_id: str) -> Session | None:
        rows = self._query("SELECT * FROM sessions WHERE id = ?", (session_id,))
        return rows[0] if rows else None

    def public_key_in_use(self, public_key: str, now_ms: int) -> bool:
        with self._lock:
            row = self._connection.execute(
                "SELECT 1 FROM sessions "
                "WHERE public_key = ? AND revoked_at_ms IS NULL AND expires_at_ms > ? LIMIT 1",
                (public_key, now_ms),
            ).fetchone()
        return row is not None

    def add(self, session: Session) -> None:
        with self._lock, self._connection:
            self._connection.execute(
                """
                INSERT INTO sessions (
                    id, public_key, client_ip, game_package_name, node_id,
                    created_at_ms, expires_at_ms, revoked_at_ms
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """,
                (
                    session.id,
                    session.public_key,
                    session.client_ip,
                    session.game_package_name,
                    session.node_id,
                    session.created_at_ms,
                    session.expires_at_ms,
                    session.revoked_at_ms,
                ),
            )

    def revoke(self, session_id: str, revoked_at_ms: int) -> Session | None:
        with self._lock, self._connection:
            row = self._connection.execute(
                "SELECT * FROM sessions WHERE id = ?", (session_id,)
            ).fetchone()
            if row is None:
                return None
            self._connection.execute(
                "UPDATE sessions SET revoked_at_ms = COALESCE(revoked_at_ms, ?) WHERE id = ?",
                (revoked_at_ms, session_id),
            )
            return _session(row)

    def expire(self, now_ms: int) -> list[Session]:
        with self._lock:
            rows = self._connection.execute(
                "SELECT * FROM sessions WHERE revoked_at_ms IS NULL AND expires_at_ms <= ?",
                (now_ms,),
            ).fetchall()
        return [_session(row) for row in rows]

    def _query(self, sql: str, parameters: tuple[object, ...]) -> list[Session]:
        with self._lock:
            rows = self._connection.execute(sql, parameters).fetchall()
        return [_session(row) for row in rows]


def _session(row: sqlite3.Row) -> Session:
    return Session(
        id=row["id"],
        public_key=row["public_key"],
        client_ip=row["client_ip"],
        game_package_name=row["game_package_name"],
        node_id=row["node_id"],
        created_at_ms=row["created_at_ms"],
        expires_at_ms=row["expires_at_ms"],
        revoked_at_ms=row["revoked_at_ms"],
    )
