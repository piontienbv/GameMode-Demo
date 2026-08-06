from __future__ import annotations

import asyncio
import contextlib
import hmac
import logging
import re
from contextlib import asynccontextmanager

from fastapi import Depends, FastAPI, Header, HTTPException, Query, Response, status
from fastapi.responses import PlainTextResponse

from .config import Settings
from .models import (
    CreateSessionRequest,
    GameResponse,
    NodeResponse,
    ProbeReport,
    ProbeTargetResponse,
    SessionConfigResponse,
    SessionStatusResponse,
)
from .service import NoAddressesAvailable, PublicKeyInUse, SessionService
from .store import SessionStore
from .wireguard import WgCli, WireGuard

LOGGER = logging.getLogger("gamevpn")
NONCE = re.compile(r"^[A-Za-z0-9_-]{1,128}$")


def create_app(
    settings: Settings | None = None,
    wireguard: WireGuard | None = None,
) -> FastAPI:
    settings = settings or Settings.from_env()
    store = SessionStore(settings.database_path)
    wireguard = wireguard or WgCli(settings.wg_interface)
    service = SessionService(settings, store, wireguard)

    @asynccontextmanager
    async def lifespan(_: FastAPI):
        if settings.manage_wireguard:
            await asyncio.to_thread(service.reconcile)
        reaper = asyncio.create_task(_reap(service, settings.cleanup_interval_seconds))
        try:
            yield
        finally:
            reaper.cancel()
            with contextlib.suppress(asyncio.CancelledError):
                await reaper
            store.close()

    app = FastAPI(
        title="Game VPN Backend",
        version="1.0.0",
        docs_url=None,
        redoc_url=None,
        lifespan=lifespan,
    )
    app.state.settings = settings
    app.state.session_service = service

    def authorize(authorization: str | None = Header(default=None)) -> None:
        prefix = "Bearer "
        supplied = authorization[len(prefix) :] if authorization and authorization.startswith(prefix) else ""
        if not supplied or not hmac.compare_digest(supplied, settings.api_token):
            raise HTTPException(
                status_code=status.HTTP_401_UNAUTHORIZED,
                detail="invalid credentials",
                headers={"WWW-Authenticate": "Bearer"},
            )

    @app.get("/healthz")
    async def health() -> dict[str, str]:
        return {"status": "ok"}

    @app.get("/v1/probe", response_class=PlainTextResponse)
    async def probe(nonce: str = Query(min_length=1, max_length=128)) -> PlainTextResponse:
        if not NONCE.fullmatch(nonce):
            raise HTTPException(status_code=400, detail="invalid nonce")
        return PlainTextResponse(
            nonce,
            headers={"Cache-Control": "no-store", "X-Content-Type-Options": "nosniff"},
        )

    @app.get("/v1/games", response_model=list[GameResponse])
    async def games() -> list[GameResponse]:
        return [
            GameResponse(id=game.id, display_name=game.display_name, package_name=game.package_name)
            for game in settings.games
        ]

    @app.get("/v1/nodes", response_model=list[NodeResponse])
    async def nodes() -> list[NodeResponse]:
        active_count = await asyncio.to_thread(service.active_count)
        capacity = service.max_clients()
        load_ratio = min(1.0, active_count / capacity) if capacity else 1.0
        availability = "full" if active_count >= capacity else "available"
        return [
            NodeResponse(
                id=settings.node_id,
                display_name=settings.node_name,
                city=settings.node_city,
                country_code=settings.node_country_code,
                host=settings.public_host,
                port=settings.wg_endpoint_port,
                probe_targets=[
                    ProbeTargetResponse(
                        id=f"{settings.node_id}-https",
                        protocol="https",
                        host=settings.public_host,
                        port=443,
                        path="/v1/probe",
                    )
                ],
                load_ratio=load_ratio,
                availability=availability,
            )
        ]

    @app.post(
        "/v1/nodes/probe-report",
        status_code=status.HTTP_204_NO_CONTENT,
        dependencies=[Depends(authorize)],
    )
    async def report_probe(_: ProbeReport) -> Response:
        return Response(status_code=status.HTTP_204_NO_CONTENT)

    @app.post(
        "/v1/tunnel-sessions",
        response_model=SessionConfigResponse,
        dependencies=[Depends(authorize)],
    )
    async def create_session(request: CreateSessionRequest) -> SessionConfigResponse:
        if request.node_id != settings.node_id:
            raise HTTPException(status_code=404, detail="node not found")
        try:
            session = await asyncio.to_thread(
                service.create,
                request.client_public_key,
                request.game_package_name,
                request.node_id,
            )
        except PublicKeyInUse as exc:
            raise HTTPException(status_code=409, detail="public key already active") from exc
        except NoAddressesAvailable as exc:
            raise HTTPException(status_code=503, detail="node is full") from exc
        return SessionConfigResponse(
            session_id=session.id,
            server_public_key=await asyncio.to_thread(wireguard.public_key),
            endpoint_host=settings.public_host,
            endpoint_port=settings.wg_endpoint_port,
            client_addresses=[f"{session.client_ip}/32"],
            allowed_ips=["0.0.0.0/0"],
            dns_servers=list(settings.dns_servers),
            game_package_name=session.game_package_name,
            expires_at_epoch_ms=session.expires_at_ms,
            persistent_keepalive_seconds=25,
        )

    @app.get(
        "/v1/tunnel-sessions/{session_id}",
        response_model=SessionStatusResponse,
        dependencies=[Depends(authorize)],
    )
    async def session_status(session_id: str) -> SessionStatusResponse:
        session = await asyncio.to_thread(store.get, session_id)
        if session is None:
            raise HTTPException(status_code=404, detail="session not found")
        await asyncio.to_thread(service.cleanup)
        current = await asyncio.to_thread(store.get, session_id)
        assert current is not None
        return SessionStatusResponse(
            active=current.active,
            expires_at_epoch_ms=current.expires_at_ms,
        )

    @app.delete(
        "/v1/tunnel-sessions/{session_id}",
        status_code=status.HTTP_204_NO_CONTENT,
        dependencies=[Depends(authorize)],
    )
    async def revoke_session(session_id: str) -> Response:
        session = await asyncio.to_thread(service.revoke, session_id)
        if session is None:
            raise HTTPException(status_code=404, detail="session not found")
        return Response(status_code=status.HTTP_204_NO_CONTENT)

    return app


async def _reap(service: SessionService, interval_seconds: int) -> None:
    while True:
        await asyncio.sleep(interval_seconds)
        try:
            removed = await asyncio.to_thread(service.cleanup)
            if removed:
                LOGGER.info("revoked %d expired session(s)", removed)
        except Exception:
            LOGGER.exception("session cleanup failed")
