from __future__ import annotations

import base64
import binascii
import re

from pydantic import BaseModel, ConfigDict, Field, field_validator, model_validator


class ApiModel(BaseModel):
    model_config = ConfigDict(populate_by_name=True, serialize_by_alias=True, extra="forbid")


class GameResponse(ApiModel):
    id: str
    display_name: str = Field(alias="displayName")
    package_name: str = Field(alias="packageName")


class ProbeTargetResponse(ApiModel):
    id: str
    protocol: str
    host: str
    port: int
    path: str | None = None


class NodeResponse(ApiModel):
    id: str
    display_name: str = Field(alias="displayName")
    city: str
    country_code: str = Field(alias="countryCode")
    host: str
    port: int
    probe_targets: list[ProbeTargetResponse] = Field(alias="probeTargets")
    load_ratio: float = Field(alias="loadRatio")
    availability: str


class ProbeMetrics(ApiModel):
    target_id: str = Field(alias="targetId", min_length=1, max_length=128)
    total_samples: int = Field(alias="totalSamples", ge=1, le=100)
    successful_samples: int = Field(alias="successfulSamples", ge=0, le=100)
    median_rtt_ms: float | None = Field(alias="medianRttMs", default=None, ge=0, le=120000)
    jitter_ms: float | None = Field(alias="jitterMs", default=None, ge=0, le=120000)
    loss_ratio: float = Field(alias="lossRatio", ge=0, le=1)

    @model_validator(mode="after")
    def consistent_samples(self) -> "ProbeMetrics":
        if self.successful_samples > self.total_samples:
            raise ValueError("successfulSamples cannot exceed totalSamples")
        if self.successful_samples and self.median_rtt_ms is None:
            raise ValueError("medianRttMs is required for successful samples")
        return self


class ProbeReport(ApiModel):
    measurements: list[ProbeMetrics] = Field(min_length=1, max_length=20)


class CreateSessionRequest(ApiModel):
    game_package_name: str = Field(alias="gamePackageName", min_length=3, max_length=255)
    node_id: str = Field(alias="nodeId", min_length=1, max_length=128)
    client_public_key: str = Field(alias="clientPublicKey")

    @field_validator("game_package_name")
    @classmethod
    def valid_package(cls, value: str) -> str:
        if not re.fullmatch(r"[A-Za-z][A-Za-z0-9_]*(?:\.[A-Za-z0-9_]+)+", value):
            raise ValueError("invalid Android package name")
        return value

    @field_validator("client_public_key")
    @classmethod
    def valid_public_key(cls, value: str) -> str:
        try:
            decoded = base64.b64decode(value, validate=True)
        except (binascii.Error, ValueError) as exc:
            raise ValueError("invalid WireGuard public key") from exc
        if len(decoded) != 32:
            raise ValueError("invalid WireGuard public key")
        return value


class SessionConfigResponse(ApiModel):
    session_id: str = Field(alias="sessionId")
    server_public_key: str = Field(alias="serverPublicKey")
    endpoint_host: str = Field(alias="endpointHost")
    endpoint_port: int = Field(alias="endpointPort")
    client_addresses: list[str] = Field(alias="clientAddresses")
    allowed_ips: list[str] = Field(alias="allowedIps")
    dns_servers: list[str] = Field(alias="dnsServers")
    game_package_name: str = Field(alias="gamePackageName")
    expires_at_epoch_ms: int = Field(alias="expiresAtEpochMs")
    persistent_keepalive_seconds: int = Field(alias="persistentKeepaliveSeconds", default=25)


class SessionStatusResponse(ApiModel):
    active: bool
    expires_at_epoch_ms: int = Field(alias="expiresAtEpochMs")
