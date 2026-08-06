from __future__ import annotations

import base64
import ipaddress
from pathlib import Path

from fastapi.testclient import TestClient

from gamevpn.app import create_app
from gamevpn.config import Game, Settings
from gamevpn.wireguard import MemoryWireGuard

PUBLIC_KEY = base64.b64encode(bytes(range(32))).decode()
SERVER_PUBLIC_KEY = base64.b64encode(bytes(range(32, 64))).decode()


def settings(tmp_path: Path) -> Settings:
    return Settings(
        database_path=tmp_path / "test.db",
        api_token="local-test-token",
        public_host="api.203-0-113-10.sslip.io",
        node_id="oracle-lab-1",
        node_name="Oracle Lab",
        node_city="Singapore",
        node_country_code="SG",
        wg_interface="gamevpn0",
        wg_endpoint_port=51830,
        wg_subnet=ipaddress.ip_network("10.66.0.0/29"),
        dns_servers=("1.1.1.1",),
        session_ttl_seconds=3600,
        cleanup_interval_seconds=3600,
        games=(Game("test", "Test Game", "com.example.game"),),
        manage_wireguard=True,
    )


def headers() -> dict[str, str]:
    return {"Authorization": "Bearer local-test-token"}


def test_public_metadata_and_probe(tmp_path: Path) -> None:
    wireguard = MemoryWireGuard(SERVER_PUBLIC_KEY)
    with TestClient(create_app(settings(tmp_path), wireguard)) as client:
        assert client.get("/healthz").json() == {"status": "ok"}
        assert client.get("/v1/probe", params={"nonce": "abc_123"}).text == "abc_123"
        assert client.get("/v1/games").json()[0]["packageName"] == "com.example.game"
        node = client.get("/v1/nodes").json()[0]
        assert node["port"] == 51830
        assert node["probeTargets"][0]["path"] == "/v1/probe"


def test_session_lifecycle_configures_and_removes_peer(tmp_path: Path) -> None:
    wireguard = MemoryWireGuard(SERVER_PUBLIC_KEY)
    with TestClient(create_app(settings(tmp_path), wireguard)) as client:
        unauthorized = client.post(
            "/v1/tunnel-sessions",
            json={
                "gamePackageName": "com.example.game",
                "nodeId": "oracle-lab-1",
                "clientPublicKey": PUBLIC_KEY,
            },
        )
        assert unauthorized.status_code == 401

        response = client.post(
            "/v1/tunnel-sessions",
            headers=headers(),
            json={
                "gamePackageName": "com.example.game",
                "nodeId": "oracle-lab-1",
                "clientPublicKey": PUBLIC_KEY,
            },
        )
        assert response.status_code == 200
        config = response.json()
        assert config["endpointPort"] == 51830
        assert config["serverPublicKey"] == SERVER_PUBLIC_KEY
        assert config["clientAddresses"] == ["10.66.0.2/32"]
        assert wireguard.configured_peers[PUBLIC_KEY] == "10.66.0.2"

        session_id = config["sessionId"]
        assert client.get(
            f"/v1/tunnel-sessions/{session_id}", headers=headers()
        ).json()["active"]
        assert client.delete(
            f"/v1/tunnel-sessions/{session_id}", headers=headers()
        ).status_code == 204
        assert PUBLIC_KEY not in wireguard.configured_peers
        assert not client.get(
            f"/v1/tunnel-sessions/{session_id}", headers=headers()
        ).json()["active"]


def test_accepts_local_game_and_rejects_duplicate_public_key(tmp_path: Path) -> None:
    wireguard = MemoryWireGuard(SERVER_PUBLIC_KEY)
    app = create_app(settings(tmp_path), wireguard)
    with TestClient(app) as client:
        payload = {
            "gamePackageName": "com.unknown.game",
            "nodeId": "oracle-lab-1",
            "clientPublicKey": PUBLIC_KEY,
        }
        assert client.post(
            "/v1/tunnel-sessions", headers=headers(), json=payload
        ).status_code == 200
        assert client.post(
            "/v1/tunnel-sessions", headers=headers(), json=payload
        ).status_code == 409


def test_expiry_cleanup_removes_peer_and_deactivates_session(tmp_path: Path) -> None:
    wireguard = MemoryWireGuard(SERVER_PUBLIC_KEY)
    app = create_app(settings(tmp_path), wireguard)
    with TestClient(app) as client:
        response = client.post(
            "/v1/tunnel-sessions",
            headers=headers(),
            json={
                "gamePackageName": "com.example.game",
                "nodeId": "oracle-lab-1",
                "clientPublicKey": PUBLIC_KEY,
            },
        )
        config = response.json()

        app.state.session_service.cleanup(config["expiresAtEpochMs"] + 1)

        assert PUBLIC_KEY not in wireguard.configured_peers
        status_response = client.get(
            f"/v1/tunnel-sessions/{config['sessionId']}",
            headers=headers(),
        )
        assert status_response.json()["active"] is False
