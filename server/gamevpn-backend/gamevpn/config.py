from __future__ import annotations

import ipaddress
import json
import os
from dataclasses import dataclass
from pathlib import Path


@dataclass(frozen=True, slots=True)
class Game:
    id: str
    display_name: str
    package_name: str


DEFAULT_GAMES = (
    Game("pubg-mobile", "PUBG Mobile", "com.tencent.ig"),
    Game("mobile-legends", "Mobile Legends", "com.mobile.legends"),
    Game("free-fire", "Free Fire", "com.dts.freefireth"),
)


@dataclass(frozen=True, slots=True)
class Settings:
    database_path: Path
    api_token: str
    public_host: str
    node_id: str
    node_name: str
    node_city: str
    node_country_code: str
    wg_interface: str
    wg_endpoint_port: int
    wg_subnet: ipaddress.IPv4Network
    dns_servers: tuple[str, ...]
    session_ttl_seconds: int
    cleanup_interval_seconds: int
    games: tuple[Game, ...]
    manage_wireguard: bool = True

    @classmethod
    def from_env(cls) -> "Settings":
        token = os.getenv("GAMEVPN_API_TOKEN", "")
        if not token:
            raise RuntimeError("GAMEVPN_API_TOKEN is required")

        public_host = os.getenv("GAMEVPN_PUBLIC_HOST", "")
        if not public_host:
            raise RuntimeError("GAMEVPN_PUBLIC_HOST is required")

        return cls(
            database_path=Path(os.getenv("GAMEVPN_DB_PATH", "/var/lib/gamevpn/gamevpn.db")),
            api_token=token,
            public_host=public_host,
            node_id=os.getenv("GAMEVPN_NODE_ID", "oracle-lab-1"),
            node_name=os.getenv("GAMEVPN_NODE_NAME", "Oracle Lab"),
            node_city=os.getenv("GAMEVPN_NODE_CITY", "Singapore"),
            node_country_code=os.getenv("GAMEVPN_NODE_COUNTRY_CODE", "SG").upper(),
            wg_interface=os.getenv("GAMEVPN_WG_INTERFACE", "gamevpn0"),
            wg_endpoint_port=_integer("GAMEVPN_WG_ENDPOINT_PORT", 51830, 1, 65535),
            wg_subnet=ipaddress.ip_network(
                os.getenv("GAMEVPN_WG_SUBNET", "10.66.0.0/24"),
                strict=True,
            ),
            dns_servers=tuple(
                item.strip()
                for item in os.getenv("GAMEVPN_DNS_SERVERS", "1.1.1.1,1.0.0.1").split(",")
                if item.strip()
            ),
            session_ttl_seconds=_integer("GAMEVPN_SESSION_TTL_SECONDS", 3600, 60, 86400),
            cleanup_interval_seconds=_integer("GAMEVPN_CLEANUP_INTERVAL_SECONDS", 30, 5, 3600),
            games=_load_games(os.getenv("GAMEVPN_GAMES_FILE")),
            manage_wireguard=os.getenv("GAMEVPN_MANAGE_WIREGUARD", "true").lower()
            in {"1", "true", "yes"},
        )


def _integer(name: str, default: int, minimum: int, maximum: int) -> int:
    value = int(os.getenv(name, str(default)))
    if value < minimum or value > maximum:
        raise RuntimeError(f"{name} must be between {minimum} and {maximum}")
    return value


def _load_games(file_name: str | None) -> tuple[Game, ...]:
    if not file_name:
        return DEFAULT_GAMES
    raw = json.loads(Path(file_name).read_text(encoding="utf-8"))
    games = tuple(
        Game(
            id=str(item["id"]),
            display_name=str(item["displayName"]),
            package_name=str(item["packageName"]),
        )
        for item in raw
    )
    if not games:
        raise RuntimeError("GAMEVPN_GAMES_FILE must contain at least one game")
    return games

