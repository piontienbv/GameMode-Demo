from __future__ import annotations

import ipaddress
import threading
import time
import uuid

from .config import Settings
from .store import Session, SessionStore
from .wireguard import WireGuard


class NoAddressesAvailable(Exception):
    pass


class PublicKeyInUse(Exception):
    pass


class SessionService:
    def __init__(self, settings: Settings, store: SessionStore, wireguard: WireGuard):
        self.settings = settings
        self.store = store
        self.wireguard = wireguard
        self._lock = threading.RLock()

    def create(self, public_key: str, game_package_name: str, node_id: str) -> Session:
        now_ms = _now_ms()
        with self._lock:
            self.cleanup(now_ms)
            if self.store.public_key_in_use(public_key, now_ms):
                raise PublicKeyInUse
            client_ip = self._allocate_ip(now_ms)
            session = Session(
                id=str(uuid.uuid4()),
                public_key=public_key,
                client_ip=client_ip,
                game_package_name=game_package_name,
                node_id=node_id,
                created_at_ms=now_ms,
                expires_at_ms=now_ms + self.settings.session_ttl_seconds * 1000,
                revoked_at_ms=None,
            )
            self.wireguard.add_peer(public_key, client_ip)
            try:
                self.store.add(session)
            except Exception:
                self.wireguard.remove_peer(public_key)
                raise
            return session

    def revoke(self, session_id: str) -> Session | None:
        with self._lock:
            session = self.store.revoke(session_id, _now_ms())
            if session is not None:
                self.wireguard.remove_peer(session.public_key)
            return session

    def cleanup(self, now_ms: int | None = None) -> int:
        now_ms = now_ms or _now_ms()
        with self._lock:
            expired = self.store.expire(now_ms)
            for session in expired:
                self.wireguard.remove_peer(session.public_key)
                self.store.revoke(session.id, now_ms)
            return len(expired)

    def reconcile(self) -> None:
        now_ms = _now_ms()
        with self._lock:
            self.cleanup(now_ms)
            active = self.store.active(now_ms)
            expected = {session.public_key: session.client_ip for session in active}
            for peer in self.wireguard.peers() - expected.keys():
                self.wireguard.remove_peer(peer)
            for public_key, client_ip in expected.items():
                self.wireguard.add_peer(public_key, client_ip)

    def active_count(self) -> int:
        return len(self.store.active(_now_ms()))

    def max_clients(self) -> int:
        return max(0, sum(1 for _ in self._candidate_addresses()))

    def _allocate_ip(self, now_ms: int) -> str:
        allocated = {item.client_ip for item in self.store.active(now_ms)}
        for address in self._candidate_addresses():
            text = str(address)
            if text not in allocated:
                return text
        raise NoAddressesAvailable

    def _candidate_addresses(self):
        hosts = self.settings.wg_subnet.hosts()
        next(hosts, None)  # Reserve the first host for gamevpn0 itself.
        yield from hosts


def _now_ms() -> int:
    return time.time_ns() // 1_000_000
