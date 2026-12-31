import asyncio
import hmac
import json
import os
from contextlib import asynccontextmanager
from pathlib import Path
from typing import Any, Dict, Optional

from fastapi import Depends, FastAPI, Header, HTTPException, Request
from fastapi.responses import FileResponse
from pydantic import BaseModel, Field

from ai_engine import call_ai_model, fetch_available_models, run_ai_security_scan
from collector import build_ai_telemetry_bundle, collect_overview, collect_security_events
from db import (
    add_chat_message,
    clear_chat_messages,
    count_pending_actions,
    create_action,
    get_action,
    get_ai_config,
    init_db,
    list_actions,
    list_chat_messages,
    list_scans,
    update_action_status,
    update_ai_config,
)
from executor import ALLOWED_ACTION_TYPES, ALLOWED_SERVICES, execute_action

API_TOKEN = os.environ.get("RILAH_GUARD_TOKEN", "").strip()
RELEASES_DIR = Path(os.environ.get("RILAH_GUARD_RELEASES_DIR", "/home/ubuntu/rilah-guard-api/releases"))


def require_auth(authorization: Optional[str] = Header(default=None)) -> None:
    if not API_TOKEN:
        raise HTTPException(status_code=500, detail="Server token belum dikonfigurasi.")
    if not authorization or not authorization.startswith("Bearer "):
        raise HTTPException(status_code=401, detail="Header Authorization Bearer wajib disertakan.")
    provided = authorization[7:].strip()
    if not hmac.compare_digest(provided, API_TOKEN):
        raise HTTPException(status_code=403, detail="Token autentikasi tidak valid.")


def _client_ip(request: Request) -> Optional[str]:
    xff = request.headers.get("x-forwarded-for", "")
    if xff:
        return xff.split(",")[0].strip()
    return request.client.host if request.client else None


async def _scheduler_loop() -> None:
    while True:
        await asyncio.sleep(60)
        try:
            cfg = get_ai_config(include_secret=True)
            interval = int(cfg.get("auto_scan_interval_minutes", 0))
            if interval <= 0:
                continue
            provider = cfg.get("provider", "openai_compatible")
            if provider != "commandcode_cli" and not cfg.get("api_key"):
                continue
            scans = list_scans(limit=1)
            if scans:
                from datetime import datetime, timezone

                last_dt = datetime.strptime(scans[0]["created_at"], "%Y-%m-%dT%H:%M:%SZ").replace(tzinfo=timezone.utc)
                elapsed_min = (datetime.now(timezone.utc) - last_dt).total_seconds() / 60.0
                if elapsed_min < interval:
                    continue
            await run_ai_security_scan(trigger_type="scheduled")
        except Exception:
            pass


@asynccontextmanager
async def lifespan(app: FastAPI):
    init_db()
    RELEASES_DIR.mkdir(parents=True, exist_ok=True)
    task = asyncio.create_task(_scheduler_loop())
    try:
        yield
    finally:
        task.cancel()


app = FastAPI(
    title="Rilah Guard Security Agent API",
    version="1.0.3",
    docs_url=None,
    redoc_url=None,
    openapi_url=None,
    lifespan=lifespan,
)


class AIConfigUpdate(BaseModel):
    provider: Optional[str] = Field(default=None, pattern="^(openai_compatible|gemini|anthropic|commandcode_cli)$")
    base_url: Optional[str] = Field(default=None, max_length=300)
    model: Optional[str] = Field(default=None, max_length=150)
    api_key: Optional[str] = Field(default=None, max_length=400)
    clear_api_key: Optional[bool] = False
    temperature: Optional[float] = Field(default=None, ge=0.0, le=1.5)
    max_tokens: Optional[int] = Field(default=None, ge=128, le=8192)
    system_prompt: Optional[str] = Field(default=None, max_length=4000)
    autonomy_mode: Optional[str] = Field(default=None, pattern="^(monitor_only|semi_auto|full_approval)$")
    auto_scan_interval_minutes: Optional[int] = Field(default=None, ge=0, le=1440)
    telegram_alerts: Optional[bool] = None


class ManualActionRequest(BaseModel):
    action_type: str
    target: str = ""
    reason: str = "Aksi manual dari aplikasi Android Rilah Guard"


class ChatRequest(BaseModel):
    message: str = Field(..., min_length=1, max_length=2000)


@app.get("/health")
async def health() -> Dict[str, str]:
    return {"status": "ok", "version": "1.0.3"}


@app.get("/api/v1/overview", dependencies=[Depends(require_auth)])
async def get_overview() -> Dict[str, Any]:
    ov = collect_overview()
    scans = list_scans(limit=1)
    cfg = get_ai_config(include_secret=False)
    ov["pending_approvals"] = count_pending_actions()
    ov["latest_scan"] = scans[0] if scans else None
    ov["ai_summary"] = {
        "provider": cfg["provider"],
        "model": cfg["model"],
        "autonomy_mode": cfg["autonomy_mode"],
        "has_api_key": cfg["has_api_key"],
    }
    ov["allowed_services"] = sorted(ALLOWED_SERVICES)
    return ov


@app.get("/api/v1/security/events", dependencies=[Depends(require_auth)])
async def get_events() -> Dict[str, Any]:
    return collect_security_events()


@app.get("/api/v1/ai-config", dependencies=[Depends(require_auth)])
async def read_ai_config() -> Dict[str, Any]:
    return get_ai_config(include_secret=False)


@app.put("/api/v1/ai-config", dependencies=[Depends(require_auth)])
async def save_ai_config(body: AIConfigUpdate) -> Dict[str, Any]:
    return update_ai_config(body.model_dump())


@app.get("/api/v1/ai-config/models", dependencies=[Depends(require_auth)])
async def list_models() -> Dict[str, Any]:
    cfg = get_ai_config(include_secret=True)
    try:
        models = await fetch_available_models(cfg)
        return {"ok": True, "provider": cfg["provider"], "models": models}
    except Exception as e:
        return {"ok": False, "provider": cfg["provider"], "models": [], "error": str(e)[:300]}


@app.post("/api/v1/ai-config/test", dependencies=[Depends(require_auth)])
async def test_ai_config() -> Dict[str, Any]:
    cfg = get_ai_config(include_secret=True)
    try:
        reply, latency_ms = await call_ai_model(
            cfg,
            messages=[{"role": "user", "content": "Balas singkat dengan tepat: OK Rilah Guard AI terhubung."}],
            system_prompt="Kamu adalah asisten uji koneksi. Balas sangat singkat.",
        )
        return {
            "ok": True,
            "provider": cfg["provider"],
            "model": cfg["model"],
            "latency_ms": latency_ms,
            "reply": reply[:240],
        }
    except Exception as e:
        return {
            "ok": False,
            "provider": cfg["provider"],
            "model": cfg["model"],
            "latency_ms": 0,
            "error": str(e)[:400],
        }


@app.get("/api/v1/ai/scans", dependencies=[Depends(require_auth)])
async def get_scans(limit: int = 15) -> Dict[str, Any]:
    return {"scans": list_scans(limit=max(1, min(limit, 50)))}


@app.post("/api/v1/ai/scan", dependencies=[Depends(require_auth)])
async def trigger_scan(request: Request) -> Dict[str, Any]:
    try:
        return await run_ai_security_scan(trigger_type="manual", request_ip=_client_ip(request))
    except Exception as e:
        raise HTTPException(status_code=502, detail=f"Gagal menjalankan scan AI: {e}")


@app.get("/api/v1/ai/chat", dependencies=[Depends(require_auth)])
async def get_chat_history() -> Dict[str, Any]:
    return {"messages": list_chat_messages(limit=40)}


@app.delete("/api/v1/ai/chat", dependencies=[Depends(require_auth)])
async def wipe_chat_history() -> Dict[str, str]:
    clear_chat_messages()
    return {"status": "cleared"}


@app.post("/api/v1/ai/chat", dependencies=[Depends(require_auth)])
async def chat_with_ai(body: ChatRequest) -> Dict[str, Any]:
    cfg = get_ai_config(include_secret=True)
    telemetry = build_ai_telemetry_bundle()
    add_chat_message("user", body.message, cfg["model"])

    history = list_chat_messages(limit=12)
    msgs = [{"role": m["role"], "content": m["content"]} for m in history]
    sys_prompt = (
        (cfg["system_prompt"] or "").strip()
        + "\n\nKonteks live telemetri VPS rilah saat ini:\n"
        + json.dumps(telemetry, ensure_ascii=False)
    )
    try:
        reply, latency_ms = await call_ai_model(cfg, messages=msgs, system_prompt=sys_prompt)
    except Exception as e:
        raise HTTPException(status_code=502, detail=f"Model AI gagal merespons: {e}")

    add_chat_message("assistant", reply, cfg["model"])
    return {
        "reply": reply,
        "model": cfg["model"],
        "latency_ms": latency_ms,
    }


@app.get("/api/v1/actions", dependencies=[Depends(require_auth)])
async def get_actions(status: Optional[str] = None, limit: int = 50) -> Dict[str, Any]:
    return {
        "pending_count": count_pending_actions(),
        "actions": list_actions(status=status, limit=max(1, min(limit, 100))),
    }


@app.post("/api/v1/actions/{action_id}/approve", dependencies=[Depends(require_auth)])
async def approve_action(action_id: int, request: Request) -> Dict[str, Any]:
    act = get_action(action_id)
    if not act:
        raise HTTPException(status_code=404, detail="Aksi tidak ditemukan.")
    if act["status"] != "pending":
        raise HTTPException(status_code=400, detail=f"Aksi sudah berstatus '{act['status']}'.")
    ok, output = execute_action(act["action_type"], act["target"], protect_ip=_client_ip(request))
    updated = update_action_status(action_id, "executed" if ok else "failed", output)
    return {"ok": ok, "action": updated}


@app.post("/api/v1/actions/{action_id}/reject", dependencies=[Depends(require_auth)])
async def reject_action(action_id: int) -> Dict[str, Any]:
    act = get_action(action_id)
    if not act:
        raise HTTPException(status_code=404, detail="Aksi tidak ditemukan.")
    if act["status"] != "pending":
        raise HTTPException(status_code=400, detail=f"Aksi sudah berstatus '{act['status']}'.")
    updated = update_action_status(action_id, "rejected", "Ditolak oleh pemilik VPS lewat aplikasi Android.")
    return {"ok": True, "action": updated}


@app.post("/api/v1/actions/manual", dependencies=[Depends(require_auth)])
async def manual_action(body: ManualActionRequest, request: Request) -> Dict[str, Any]:
    if body.action_type not in ALLOWED_ACTION_TYPES:
        raise HTTPException(status_code=400, detail=f"Aksi tidak diizinkan: {body.action_type}")
    ok, output = execute_action(body.action_type, body.target, protect_ip=_client_ip(request))
    aid = create_action(
        source="manual",
        action_type=body.action_type,
        target=body.target,
        reason=body.reason,
        risk_level="medium",
        status="executed" if ok else "failed",
        result_output=output,
    )
    return {"ok": ok, "action": get_action(aid)}


# --- Self-Hosted In-App OTA Update Endpoints ---

@app.get("/api/v1/app/update", dependencies=[Depends(require_auth)])
async def get_app_update_metadata() -> Dict[str, Any]:
    meta_file = RELEASES_DIR / "latest.json"
    apk_file = RELEASES_DIR / "RilahGuard-latest.apk"
    if not meta_file.exists() or not apk_file.exists():
        return {"available": False, "version_code": 0, "version_name": "", "changelog": "", "sha256": "", "apk_size_bytes": 0}
    data = json.loads(meta_file.read_text(encoding="utf-8"))
    data["available"] = True
    data["download_path"] = "/api/v1/app/update/apk"
    return data


@app.get("/api/v1/app/update/apk", dependencies=[Depends(require_auth)])
async def download_latest_apk():
    apk_file = RELEASES_DIR / "RilahGuard-latest.apk"
    if not apk_file.exists():
        raise HTTPException(status_code=404, detail="File APK update belum tersedia di server.")
    return FileResponse(
        path=str(apk_file),
        media_type="application/vnd.android.package-archive",
        filename="RilahGuard-latest.apk",
    )
