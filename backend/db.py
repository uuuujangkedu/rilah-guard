import json
import os
import sqlite3
from datetime import datetime, timezone
from pathlib import Path
from typing import Any, Dict, List, Optional

DATA_DIR = Path(os.environ.get("RILAH_GUARD_DATA_DIR", "/home/ubuntu/rilah-guard-api/data"))
DB_PATH = DATA_DIR / "guard.db"
VPS_LABEL = os.environ.get("RILAH_GUARD_VPS_LABEL", "Ubuntu VPS")

DEFAULT_SYSTEM_PROMPT = (
    f"Kamu adalah AI Security Guardian untuk VPS Linux Ubuntu ({VPS_LABEL}). "
    "Tugasmu menganalisis telemetri keamanan nyata (SSH auth failures, Fail2Ban, UFW, listening ports, "
    "status layanan, penggunaan CPU/RAM/Disk, dan update keamanan) secara objektif. "
    "JANGAN mengarang data yang tidak ada di telemetri. "
    "Hanya usulkan aksi mitigasi jika ada bukti ancaman nyata (misalnya IP publik yang melakukan brute-force SSH "
    "atau layanan penting yang berhenti). Jawab dalam Bahasa Indonesia yang ringkas, teknis, dan jelas."
)


def utc_now() -> str:
    return datetime.now(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")


def get_conn() -> sqlite3.Connection:
    DATA_DIR.mkdir(parents=True, exist_ok=True)
    os.chmod(DATA_DIR, 0o700)
    conn = sqlite3.connect(str(DB_PATH), timeout=20)
    conn.row_factory = sqlite3.Row
    return conn


def init_db() -> None:
    conn = get_conn()
    try:
        conn.executescript(
            """
            CREATE TABLE IF NOT EXISTS ai_config (
                id INTEGER PRIMARY KEY CHECK (id = 1),
                provider TEXT NOT NULL DEFAULT 'openai_compatible',
                base_url TEXT NOT NULL DEFAULT 'http://127.0.0.1:20128/v1',
                model TEXT NOT NULL DEFAULT 'gemini-2.5-flash',
                api_key TEXT NOT NULL DEFAULT '',
                temperature REAL NOT NULL DEFAULT 0.2,
                max_tokens INTEGER NOT NULL DEFAULT 1200,
                system_prompt TEXT NOT NULL,
                autonomy_mode TEXT NOT NULL DEFAULT 'semi_auto',
                auto_scan_interval_minutes INTEGER NOT NULL DEFAULT 60,
                telegram_alerts INTEGER NOT NULL DEFAULT 1,
                updated_at TEXT NOT NULL
            );

            CREATE TABLE IF NOT EXISTS scans (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                created_at TEXT NOT NULL,
                trigger_type TEXT NOT NULL,
                provider TEXT NOT NULL,
                model TEXT NOT NULL,
                status TEXT NOT NULL,
                risk_score INTEGER NOT NULL,
                summary TEXT NOT NULL,
                findings_json TEXT NOT NULL,
                recommendations_json TEXT NOT NULL,
                raw_response TEXT NOT NULL,
                latency_ms INTEGER NOT NULL DEFAULT 0
            );

            CREATE TABLE IF NOT EXISTS actions (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                created_at TEXT NOT NULL,
                updated_at TEXT NOT NULL,
                source TEXT NOT NULL,
                action_type TEXT NOT NULL,
                target TEXT NOT NULL,
                reason TEXT NOT NULL,
                risk_level TEXT NOT NULL,
                status TEXT NOT NULL,
                result_output TEXT NOT NULL DEFAULT '',
                scan_id INTEGER
            );

            CREATE TABLE IF NOT EXISTS chat_messages (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                created_at TEXT NOT NULL,
                role TEXT NOT NULL,
                content TEXT NOT NULL,
                model TEXT NOT NULL DEFAULT ''
            );
            """
        )
        cur = conn.execute("SELECT id FROM ai_config WHERE id = 1").fetchone()
        if not cur:
            conn.execute(
                """
                INSERT INTO ai_config (
                    id, provider, base_url, model, api_key, temperature, max_tokens,
                    system_prompt, autonomy_mode, auto_scan_interval_minutes, telegram_alerts, updated_at
                ) VALUES (1, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                (
                    "openai_compatible",
                    "http://127.0.0.1:20128/v1",
                    "gemini-2.5-flash",
                    "",
                    0.2,
                    1200,
                    DEFAULT_SYSTEM_PROMPT,
                    "semi_auto",
                    60,
                    1,
                    utc_now(),
                ),
            )
        conn.commit()
    finally:
        conn.close()
    if DB_PATH.exists():
        os.chmod(DB_PATH, 0o600)


def mask_api_key(key: str) -> str:
    if not key:
        return ""
    if len(key) <= 8:
        return "*" * len(key)
    return f"{key[:4]}...{key[-4:]}"


def get_ai_config(include_secret: bool = False) -> Dict[str, Any]:
    conn = get_conn()
    try:
        row = conn.execute("SELECT * FROM ai_config WHERE id = 1").fetchone()
        data = dict(row)
        data["has_api_key"] = bool(data["api_key"])
        data["api_key_masked"] = mask_api_key(data["api_key"])
        data["telegram_alerts"] = bool(data["telegram_alerts"])
        if not include_secret:
            data.pop("api_key", None)
        return data
    finally:
        conn.close()


def update_ai_config(updates: Dict[str, Any]) -> Dict[str, Any]:
    allowed = {
        "provider",
        "base_url",
        "model",
        "api_key",
        "temperature",
        "max_tokens",
        "system_prompt",
        "autonomy_mode",
        "auto_scan_interval_minutes",
        "telegram_alerts",
    }
    clean = {}
    for k, v in updates.items():
        if k not in allowed or v is None:
            continue
        if k == "api_key" and v == "":
            # Empty string keeps existing key unless clear_api_key is explicitly passed
            continue
        if k == "telegram_alerts":
            v = 1 if v else 0
        clean[k] = v

    if updates.get("clear_api_key") is True:
        clean["api_key"] = ""

    clean["updated_at"] = utc_now()
    sets = ", ".join(f"{k} = ?" for k in clean.keys())
    vals = list(clean.values())

    conn = get_conn()
    try:
        conn.execute(f"UPDATE ai_config SET {sets} WHERE id = 1", vals)
        conn.commit()
    finally:
        conn.close()
    return get_ai_config(include_secret=False)


def insert_scan(
    trigger_type: str,
    provider: str,
    model: str,
    status: str,
    risk_score: int,
    summary: str,
    findings: List[Dict[str, Any]],
    recommendations: List[str],
    raw_response: str,
    latency_ms: int,
) -> int:
    conn = get_conn()
    try:
        cur = conn.execute(
            """
            INSERT INTO scans (
                created_at, trigger_type, provider, model, status, risk_score,
                summary, findings_json, recommendations_json, raw_response, latency_ms
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """,
            (
                utc_now(),
                trigger_type,
                provider,
                model,
                status,
                int(risk_score),
                summary,
                json.dumps(findings, ensure_ascii=False),
                json.dumps(recommendations, ensure_ascii=False),
                raw_response[:16000],
                int(latency_ms),
            ),
        )
        conn.commit()
        return int(cur.lastrowid)
    finally:
        conn.close()


def list_scans(limit: int = 20) -> List[Dict[str, Any]]:
    conn = get_conn()
    try:
        rows = conn.execute(
            "SELECT * FROM scans ORDER BY id DESC LIMIT ?", (limit,)
        ).fetchall()
        out = []
        for r in rows:
            d = dict(r)
            d["findings"] = json.loads(d.pop("findings_json", "[]"))
            d["recommendations"] = json.loads(d.pop("recommendations_json", "[]"))
            out.append(d)
        return out
    finally:
        conn.close()


def create_action(
    source: str,
    action_type: str,
    target: str,
    reason: str,
    risk_level: str,
    status: str,
    result_output: str = "",
    scan_id: Optional[int] = None,
) -> int:
    now = utc_now()
    conn = get_conn()
    try:
        cur = conn.execute(
            """
            INSERT INTO actions (
                created_at, updated_at, source, action_type, target, reason,
                risk_level, status, result_output, scan_id
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """,
            (now, now, source, action_type, target, reason, risk_level, status, result_output, scan_id),
        )
        conn.commit()
        return int(cur.lastrowid)
    finally:
        conn.close()


def get_action(action_id: int) -> Optional[Dict[str, Any]]:
    conn = get_conn()
    try:
        row = conn.execute("SELECT * FROM actions WHERE id = ?", (action_id,)).fetchone()
        return dict(row) if row else None
    finally:
        conn.close()


def update_action_status(action_id: int, status: str, result_output: str) -> Dict[str, Any]:
    conn = get_conn()
    try:
        conn.execute(
            "UPDATE actions SET status = ?, result_output = ?, updated_at = ? WHERE id = ?",
            (status, result_output[:4000], utc_now(), action_id),
        )
        conn.commit()
        row = conn.execute("SELECT * FROM actions WHERE id = ?", (action_id,)).fetchone()
        return dict(row)
    finally:
        conn.close()


def list_actions(status: Optional[str] = None, limit: int = 50) -> List[Dict[str, Any]]:
    conn = get_conn()
    try:
        if status:
            rows = conn.execute(
                "SELECT * FROM actions WHERE status = ? ORDER BY id DESC LIMIT ?",
                (status, limit),
            ).fetchall()
        else:
            rows = conn.execute(
                "SELECT * FROM actions ORDER BY id DESC LIMIT ?", (limit,)
            ).fetchall()
        return [dict(r) for r in rows]
    finally:
        conn.close()


def count_pending_actions() -> int:
    conn = get_conn()
    try:
        row = conn.execute("SELECT COUNT(*) AS c FROM actions WHERE status = 'pending'").fetchone()
        return int(row["c"])
    finally:
        conn.close()


def add_chat_message(role: str, content: str, model: str = "") -> int:
    conn = get_conn()
    try:
        cur = conn.execute(
            "INSERT INTO chat_messages (created_at, role, content, model) VALUES (?, ?, ?, ?)",
            (utc_now(), role, content, model),
        )
        conn.commit()
        return int(cur.lastrowid)
    finally:
        conn.close()


def list_chat_messages(limit: int = 40) -> List[Dict[str, Any]]:
    conn = get_conn()
    try:
        rows = conn.execute(
            "SELECT * FROM (SELECT * FROM chat_messages ORDER BY id DESC LIMIT ?) ORDER BY id ASC",
            (limit,),
        ).fetchall()
        return [dict(r) for r in rows]
    finally:
        conn.close()


def clear_chat_messages() -> None:
    conn = get_conn()
    try:
        conn.execute("DELETE FROM chat_messages")
        conn.commit()
    finally:
        conn.close()
