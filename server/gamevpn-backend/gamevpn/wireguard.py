from __future__ import annotations

import subprocess
from dataclasses import dataclass, field
from typing import Protocol


class WireGuard(Protocol):
    def public_key(self) -> str: ...
    def peers(self) -> set[str]: ...
    def add_peer(self, public_key: str, client_ip: str) -> None: ...
    def remove_peer(self, public_key: str) -> None: ...


@dataclass(slots=True)
class WgCli:
    interface: str
    timeout_seconds: int = 5

    def public_key(self) -> str:
        return self._run("show", self.interface, "public-key").strip()

    def peers(self) -> set[str]:
        output = self._run("show", self.interface, "peers")
        return {line for line in output.splitlines() if line}

    def add_peer(self, public_key: str, client_ip: str) -> None:
        self._run(
            "set",
            self.interface,
            "peer",
            public_key,
            "allowed-ips",
            f"{client_ip}/32",
        )

    def remove_peer(self, public_key: str) -> None:
        self._run("set", self.interface, "peer", public_key, "remove")

    def _run(self, *arguments: str) -> str:
        completed = subprocess.run(
            ["wg", *arguments],
            check=True,
            capture_output=True,
            text=True,
            timeout=self.timeout_seconds,
        )
        return completed.stdout


@dataclass(slots=True)
class MemoryWireGuard:
    server_public_key: str
    configured_peers: dict[str, str] = field(default_factory=dict)

    def public_key(self) -> str:
        return self.server_public_key

    def peers(self) -> set[str]:
        return set(self.configured_peers)

    def add_peer(self, public_key: str, client_ip: str) -> None:
        self.configured_peers[public_key] = client_ip

    def remove_peer(self, public_key: str) -> None:
        self.configured_peers.pop(public_key, None)

