import asyncio
import json
import os
import re
import time
from pathlib import Path
from typing import Any, Dict, List, Optional, Tuple

import httpx

from collector import build_ai_telemetry_bundle
from db import create_action, get_ai_config, insert_scan
from executor import ALLOWED_ACTION_TYPES, ALLOWED_SERVICES, execute_action, validate_public_ip

SCAN_JSON_INSTRUCTION = """
WAJIB balas HANYA dalam format JSON valid (tanpa markdown fence, tanpa teks lain di luar JSON) dengan skema persis berikut:
{
  "status": "AMAN" | "PERHATIAN" | "KRITIS",
  "risk_score": 0..100,
  "summary": "Ringkasan 2-3 kalimat kondisi keamanan VPS saat ini.",
  "findings": [
    {
      "severity": "critical" | "high" | "medium" | "low" | "info",
      "title": "Judul temuan singkat",
      "evidence": "Bukti nyata dari telemetri",
      "recommendation": "Langkah perbaikan konkret"
    }
  ],
  "recommendations": ["Langkah prioritas 1", "Langkah prioritas 2"],
  "proposed_actions": [
    {
      "action_type": "ban_ip" | "unban_ip" | "restart_service" | "reload_caddy",
      "target": "IP publik atau nama service allowlisted",
      "reason": "Alasan spesifik berbasis bukti telemetri",
      "risk_level": "low" | "medium" | "high"
    }
  ]
}
Catatan guardrail:
- Hanya isi proposed_actions jika benar-benar ada ancaman aktif (mis. IP publik dengan percobaan SSH gagal >= 5 kali yang belum diban, atau service penting yang tidak aktif). Jika VPS aman, isi proposed_actions: [].
- Nama service yang diizinkan hanya: caddy, mariadb, php8.5-fpm, supervisor, fail2ban, bengkelcatat, stationeryiq.
"""


async def _call_commandcode_cli(prompt_text: str) -> Tuple[str, int]:
    t0 = time.monotonic()
    proc = await asyncio.create_subprocess_exec(
        "command-code",
        "-p",
        prompt_text,
        "--plan",
        "--no-session",
        "--skip-onboarding",
        "--no-auto-update",
        "--max-turns",
        "2",
        cwd="/home/ubuntu/vps-security-monitor",
        stdout=asyncio.subprocess.PIPE,
        stderr=asyncio.subprocess.PIPE,
    )
    try:
        stdout, stderr = await asyncio.wait_for(proc.communicate(), timeout=90.0)
    except asyncio.TimeoutError:
        proc.kill()
        raise RuntimeError("Command Code CLI timeout (>90 detik).")

    out_text = (stdout or b"").decode("utf-8", errors="ignore").strip()
    err_text = (stderr or b"").decode("utf-8", errors="ignore").strip()
    if proc.returncode not in (0, 8) and not out_text:
        raise RuntimeError(f"Command Code CLI gagal (exit={proc.returncode}): {err_text[:300]}")
    if not out_text:
        raise RuntimeError(f"Command Code CLI tidak mengembalikan teks. stderr={err_text[:250]}")
    latency_ms = int((time.monotonic() - t0) * 1000)
    return out_text, latency_ms


async def call_ai_model(
    cfg: Dict[str, Any],
    messages: List[Dict[str, str]],
    system_prompt: str,
) -> Tuple[str, int]:
    provider = (cfg.get("provider") or "openai_compatible").strip()
    base_url = (cfg.get("base_url") or "").strip().rstrip("/")
    model = (cfg.get("model") or "").strip()
    api_key = (cfg.get("api_key") or "").strip()
    temperature = float(cfg.get("temperature", 0.2))
    max_tokens = int(cfg.get("max_tokens", 1200))

    if provider == "commandcode_cli":
        convo = "\n\n".join(f"[{m['role'].upper()}]\n{m['content']}" for m in messages)
        full_prompt = (
            f"{system_prompt}\n\n"
            "ATURAN PENTING: JANGAN menjalankan perintah shell apa pun dan JANGAN membaca/mengubah file apa pun. "
            "Jawab langsung berdasarkan konteks berikut:\n\n"
            f"{convo}"
        )
        return await _call_commandcode_cli(full_prompt)

    if not model:
        raise ValueError("Model AI belum diisi di konfigurasi.")

    t0 = time.monotonic()
    async with httpx.AsyncClient(timeout=60.0) as client:
        if provider == "openai_compatible":
            if not base_url:
                base_url = "http://127.0.0.1:20128/v1"
            url = f"{base_url}/chat/completions" if not base_url.endswith("/chat/completions") else base_url
            headers = {"Content-Type": "application/json"}
            if api_key:
                headers["Authorization"] = f"Bearer {api_key}"
            payload = {
                "model": model,
                "temperature": temperature,
                "max_tokens": max_tokens,
                "messages": [{"role": "system", "content": system_prompt}] + messages,
            }
            resp = await client.post(url, headers=headers, json=payload)
            resp.raise_for_status()
            data = resp.json()
            text = data["choices"][0]["message"]["content"]

        elif provider == "gemini":
            if not base_url:
                base_url = "https://generativelanguage.googleapis.com/v1beta"
            if not api_key:
                raise ValueError("API Key Google Gemini wajib diisi.")
            url = f"{base_url}/models/{model}:generateContent"
            contents = []
            for m in messages:
                role = "model" if m["role"] == "assistant" else "user"
                contents.append({"role": role, "parts": [{"text": m["content"]}]})
            payload = {
                "systemInstruction": {"parts": [{"text": system_prompt}]},
                "contents": contents,
                "generationConfig": {
                    "temperature": temperature,
                    "maxOutputTokens": max_tokens,
                },
            }
            resp = await client.post(url, params={"key": api_key}, json=payload)
            resp.raise_for_status()
            data = resp.json()
            parts = data["candidates"][0]["content"]["parts"]
            text = "".join(p.get("text", "") for p in parts)

        elif provider == "anthropic":
            if not base_url:
                base_url = "https://api.anthropic.com"
            if not api_key:
                raise ValueError("API Key wajib diisi untuk provider Anthropic.")
            url = f"{base_url}/v1/messages" if not base_url.endswith("/v1/messages") else base_url
            headers = {
                "Content-Type": "application/json",
                "x-api-key": api_key,
                "anthropic-version": "2023-06-01",
            }
            payload = {
                "model": model,
                "max_tokens": max_tokens,
                "temperature": temperature,
                "system": system_prompt,
                "messages": messages,
            }
            resp = await client.post(url, headers=headers, json=payload)
            resp.raise_for_status()
            data = resp.json()
            text = "".join(b.get("text", "") for b in data.get("content", []) if b.get("type") == "text")

        else:
            raise ValueError(f"Provider tidak didukung: {provider}")

    latency_ms = int((time.monotonic() - t0) * 1000)
    return text.strip(), latency_ms


async def fetch_available_models(cfg: Dict[str, Any]) -> List[str]:
    provider = (cfg.get("provider") or "openai_compatible").strip()
    base_url = (cfg.get("base_url") or "").strip().rstrip("/")
    api_key = (cfg.get("api_key") or "").strip()

    if provider == "commandcode_cli":
        return ["command-code-default (VPS)"]

    if provider == "gemini":
        if not base_url:
            base_url = "https://generativelanguage.googleapis.com/v1beta"
        if not api_key:
            return ["gemini-2.5-flash", "gemini-2.5-pro", "gemini-2.0-flash"]
        try:
            async with httpx.AsyncClient(timeout=15.0) as client:
                r = await client.get(f"{base_url}/models", params={"key": api_key})
                r.raise_for_status()
                models = []
                for m in r.json().get("models", []):
                    methods = m.get("supportedGenerationMethods", [])
                    if "generateContent" in methods:
                        name = str(m.get("name", "")).replace("models/", "")
                        if name:
                            models.append(name)
                return models[:40] or ["gemini-2.5-flash", "gemini-2.5-pro"]
        except Exception:
            return ["gemini-2.5-flash", "gemini-2.5-pro", "gemini-2.0-flash"]

    if provider == "openai_compatible":
        if not base_url:
            base_url = "http://127.0.0.1:20128/v1"
        url = f"{base_url}/models" if not base_url.endswith("/models") else base_url
        headers = {}
        if api_key:
            headers["Authorization"] = f"Bearer {api_key}"
        async with httpx.AsyncClient(timeout=15.0) as client:
            r = await client.get(url, headers=headers)
            r.raise_for_status()
            data = r.json().get("data", [])
            return [str(m["id"]) for m in data if isinstance(m, dict) and m.get("id")][:60]

    return []


def _extract_json_block(text: str) -> Dict[str, Any]:
    cleaned = text.strip()
    fence = re.search(r"```(?:json)?\s*(\{.*?\})\s*```", cleaned, flags=re.DOTALL)
    if fence:
        cleaned = fence.group(1)
    else:
        start = cleaned.find("{")
        end = cleaned.rfind("}")
        if start != -1 and end > start:
            cleaned = cleaned[start : end + 1]
    return json.loads(cleaned)


async def _send_telegram_alert(text: str) -> None:
    token = os.environ.get("TELEGRAM_BOT_TOKEN", "").strip()
    chat_id = os.environ.get("TELEGRAM_CHAT_ID", "").strip()
    env_path = Path(os.environ.get("TELEGRAM_ENV_FILE", "/home/ubuntu/.hermes/.env"))
    if not token and env_path.exists():
        for line in env_path.read_text(errors="ignore").splitlines():
            if line.startswith("TELEGRAM_BOT_TOKEN="):
                token = line.split("=", 1)[1].strip().strip('"').strip("'")
                break
    if not token or not chat_id:
        return
    try:
        async with httpx.AsyncClient(timeout=10.0) as client:
            await client.post(
                f"https://api.telegram.org/bot{token}/sendMessage",
                data={"chat_id": chat_id, "text": text[:3900], "disable_web_page_preview": "true"},
            )
    except Exception:
        pass


async def run_ai_security_scan(
    trigger_type: str = "manual",
    request_ip: Optional[str] = None,
) -> Dict[str, Any]:
    cfg = get_ai_config(include_secret=True)
    telemetry = build_ai_telemetry_bundle()
    system_prompt = (cfg["system_prompt"] or "").strip() + "\n\n" + SCAN_JSON_INSTRUCTION

    user_content = (
        "Analisis telemetri keamanan VPS berikut dan keluarkan JSON sesuai skema:\n"
        + json.dumps(telemetry, ensure_ascii=False, indent=2)
    )
    raw_text, latency_ms = await call_ai_model(
        cfg,
        messages=[{"role": "user", "content": user_content}],
        system_prompt=system_prompt,
    )

    try:
        parsed = _extract_json_block(raw_text)
    except Exception:
        parsed = {
            "status": "PERHATIAN",
            "risk_score": 100 - int(telemetry.get("deterministic_score", 80)),
            "summary": raw_text[:600],
            "findings": [],
            "recommendations": [],
            "proposed_actions": [],
        }

    status = str(parsed.get("status", "AMAN")).upper()
    if status not in {"AMAN", "PERHATIAN", "KRITIS"}:
        status = "PERHATIAN"
    risk_score = max(0, min(100, int(parsed.get("risk_score", 15))))
    summary = str(parsed.get("summary", "")).strip() or "Analisis selesai."
    findings = parsed.get("findings") if isinstance(parsed.get("findings"), list) else []
    recommendations = parsed.get("recommendations") if isinstance(parsed.get("recommendations"), list) else []
    proposed = parsed.get("proposed_actions") if isinstance(parsed.get("proposed_actions"), list) else []

    scan_id = insert_scan(
        trigger_type=trigger_type,
        provider=cfg["provider"],
        model=cfg["model"],
        status=status,
        risk_score=risk_score,
        summary=summary,
        findings=findings,
        recommendations=recommendations,
        raw_response=raw_text,
        latency_ms=latency_ms,
    )

    autonomy = cfg.get("autonomy_mode", "semi_auto")
    banned_set = set(telemetry.get("fail2ban", {}).get("banned_ips", []))
    attacker_ips = {a["ip"]: a["attempts"] for a in telemetry.get("ssh", {}).get("top_attackers", [])}
    created_actions: List[Dict[str, Any]] = []

    for item in proposed[:6]:
        if not isinstance(item, dict):
            continue
        atype = str(item.get("action_type", "")).strip()
        target = str(item.get("target", "")).strip()
        reason = str(item.get("reason", "Usulan AI Security Guardian")).strip()
        risk_level = str(item.get("risk_level", "medium")).lower()
        if risk_level not in {"low", "medium", "high"}:
            risk_level = "medium"
        if atype not in ALLOWED_ACTION_TYPES or not target:
            continue
        if atype == "restart_service" and target not in ALLOWED_SERVICES:
            continue
        if atype == "ban_ip":
            ok_ip, ip_clean = validate_public_ip(target, protect_ip=request_ip)
            if not ok_ip or ip_clean in banned_set:
                continue
            target = ip_clean

        if autonomy == "monitor_only":
            continue

        if autonomy == "semi_auto" and atype == "ban_ip" and attacker_ips.get(target, 0) >= 3:
            ok_exec, out_exec = execute_action("ban_ip", target, protect_ip=request_ip)
            act_status = "executed" if ok_exec else "failed"
            aid = create_action(
                source="ai_auto",
                action_type=atype,
                target=target,
                reason=reason,
                risk_level=risk_level,
                status=act_status,
                result_output=out_exec,
                scan_id=scan_id,
            )
            created_actions.append({"id": aid, "action_type": atype, "target": target, "status": act_status})
        else:
            aid = create_action(
                source="ai_proposal",
                action_type=atype,
                target=target,
                reason=reason,
                risk_level=risk_level,
                status="pending",
                result_output="",
                scan_id=scan_id,
            )
            created_actions.append({"id": aid, "action_type": atype, "target": target, "status": "pending"})

    if cfg.get("telegram_alerts") and status in {"PERHATIAN", "KRITIS"}:
        msg = (
            f"Rilah Guard AI ({status} | Risk {risk_score}/100)\n"
            f"Model: {cfg['model']}\n"
            f"{summary}\n"
            f"Aksi tercatat: {len(created_actions)}"
        )
        await _send_telegram_alert(msg)

    return {
        "scan_id": scan_id,
        "status": status,
        "risk_score": risk_score,
        "summary": summary,
        "findings": findings,
        "recommendations": recommendations,
        "actions_created": created_actions,
        "provider": cfg["provider"],
        "model": cfg["model"],
        "latency_ms": latency_ms,
    }
