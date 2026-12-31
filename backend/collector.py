import json
import os
import re
import shutil
import socket
import subprocess
import time
from collections import Counter
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
from typing import Any, Dict, List, Tuple

SYSTEM_SERVICES = [
    "mariadb",
    "php8.5-fpm",
    "supervisor",
    "fail2ban",
    "docker",
    "caddy",
    "bengkelcatat",
    "stationeryiq",
]

USER_SERVICES = [
    "9router.service",
    "hermes-gateway.service",
    "second-brain-normalize.path",
]

IPV4_RE = re.compile(r"\b(?:[0-9]{1,3}\.){3}[0-9]{1,3}\b")
DOMAIN_HEADER_RE = re.compile(r"^([a-zA-Z0-9.-]+\.[a-zA-Z]{2,})(?:\s*,\s*[a-zA-Z0-9.-]+\.[a-zA-Z]{2,})*\s*\{$")
_DOMAIN_CACHE: Dict[str, Any] = {"ts": 0.0, "items": []}


def _run(cmd: List[str], timeout: int = 8, env: Dict[str, str] | None = None) -> Tuple[int, str]:
    try:
        p = subprocess.run(
            cmd,
            capture_output=True,
            text=True,
            timeout=timeout,
            env=env,
            check=False,
        )
        out = (p.stdout or "").strip()
        if not out and p.stderr:
            out = p.stderr.strip()
        return p.returncode, out
    except Exception as e:
        return -1, str(e)


def _read_meminfo() -> Dict[str, Any]:
    vals: Dict[str, int] = {}
    try:
        for line in Path("/proc/meminfo").read_text().splitlines():
            parts = line.split()
            if len(parts) >= 2:
                vals[parts[0].rstrip(":")] = int(parts[1])  # kB
    except Exception:
        pass
    mem_total = vals.get("MemTotal", 0)
    mem_avail = vals.get("MemAvailable", 0)
    mem_used = max(mem_total - mem_avail, 0)
    swap_total = vals.get("SwapTotal", 0)
    swap_free = vals.get("SwapFree", 0)
    swap_used = max(swap_total - swap_free, 0)
    return {
        "ram_total_mb": round(mem_total / 1024, 1),
        "ram_used_mb": round(mem_used / 1024, 1),
        "ram_available_mb": round(mem_avail / 1024, 1),
        "ram_percent": round((mem_used / mem_total) * 100, 1) if mem_total else 0.0,
        "swap_total_mb": round(swap_total / 1024, 1),
        "swap_used_mb": round(swap_used / 1024, 1),
        "swap_percent": round((swap_used / swap_total) * 100, 1) if swap_total else 0.0,
    }


def _read_load_and_uptime() -> Dict[str, Any]:
    load1 = load5 = load15 = 0.0
    uptime_seconds = 0
    try:
        parts = Path("/proc/loadavg").read_text().split()
        load1, load5, load15 = float(parts[0]), float(parts[1]), float(parts[2])
    except Exception:
        pass
    try:
        uptime_seconds = int(float(Path("/proc/uptime").read_text().split()[0]))
    except Exception:
        pass
    return {
        "cpu_cores": os.cpu_count() or 1,
        "load_1m": load1,
        "load_5m": load5,
        "load_15m": load15,
        "uptime_seconds": uptime_seconds,
    }


def _read_disk() -> Dict[str, Any]:
    du = shutil.disk_usage("/")
    return {
        "disk_total_gb": round(du.total / (1024 ** 3), 2),
        "disk_used_gb": round(du.used / (1024 ** 3), 2),
        "disk_free_gb": round(du.free / (1024 ** 3), 2),
        "disk_percent": round((du.used / du.total) * 100, 1) if du.total else 0.0,
    }


def _collect_services() -> Dict[str, Any]:
    sys_list = []
    for name in SYSTEM_SERVICES:
        rc, out = _run(["systemctl", "is-active", name], timeout=4)
        status = out.splitlines()[0].strip() if out else "unknown"
        sys_list.append({"name": name, "status": status, "kind": "systemd", "restartable": True})

    user_env = os.environ.copy()
    user_env["XDG_RUNTIME_DIR"] = f"/run/user/{os.getuid()}"
    user_list = []
    for name in USER_SERVICES:
        rc, out = _run(["systemctl", "--user", "is-active", name], timeout=4, env=user_env)
        status = out.splitlines()[0].strip() if out else "unknown"
        user_list.append({"name": name, "status": status, "kind": "user_systemd", "restartable": False})

    pm2_list = []
    rc, out = _run(["pm2", "jlist"], timeout=6)
    if rc == 0 and out.startswith("["):
        try:
            for item in json.loads(out):
                pm2_list.append(
                    {
                        "name": item.get("name", ""),
                        "status": item.get("pm2_env", {}).get("status", "unknown"),
                        "restarts": item.get("pm2_env", {}).get("restart_time", 0),
                        "memory_mb": round((item.get("monit", {}).get("memory", 0) or 0) / (1024 * 1024), 1),
                    }
                )
        except Exception:
            pass

    docker_list = []
    rc, out = _run(["sudo", "-n", "docker", "ps", "-a", "--format", "{{.Names}}|{{.Status}}|{{.Image}}"], timeout=5)
    if rc == 0 and out:
        for line in out.splitlines():
            parts = line.split("|")
            if len(parts) >= 2:
                docker_list.append(
                    {
                        "name": parts[0],
                        "status": parts[1],
                        "image": parts[2] if len(parts) > 2 else "",
                    }
                )

    return {
        "system": sys_list,
        "user": user_list,
        "pm2": pm2_list,
        "docker": docker_list,
    }


def _collect_ufw() -> Dict[str, Any]:
    rc, out = _run(["sudo", "-n", "ufw", "status"], timeout=5)
    active = False
    rules: List[str] = []
    if rc == 0:
        for line in out.splitlines():
            s = line.strip()
            if s.startswith("Status:"):
                active = "active" in s.lower() and "inactive" not in s.lower()
            elif s and not s.startswith("To") and not s.startswith("--"):
                rules.append(s)
    return {"active": active, "rules": rules[:40]}


def _collect_fail2ban() -> Dict[str, Any]:
    rc, out = _run(["sudo", "-n", "fail2ban-client", "status", "sshd"], timeout=5)
    currently_failed = 0
    total_failed = 0
    currently_banned = 0
    total_banned = 0
    banned_ips: List[str] = []
    if rc == 0:
        for line in out.splitlines():
            if "Currently failed:" in line:
                currently_failed = int(line.split(":")[-1].strip() or 0)
            elif "Total failed:" in line:
                total_failed = int(line.split(":")[-1].strip() or 0)
            elif "Currently banned:" in line:
                currently_banned = int(line.split(":")[-1].strip() or 0)
            elif "Total banned:" in line:
                total_banned = int(line.split(":")[-1].strip() or 0)
            elif "Banned IP list:" in line:
                raw = line.split("Banned IP list:")[-1].strip()
                banned_ips = [ip for ip in raw.split() if ip]
    return {
        "active": rc == 0,
        "currently_failed": currently_failed,
        "total_failed": total_failed,
        "currently_banned": currently_banned,
        "total_banned": total_banned,
        "banned_ips": banned_ips,
    }


def _collect_ssh_events() -> Dict[str, Any]:
    rc, out = _run(
        ["sudo", "-n", "journalctl", "-u", "ssh", "--since", "24 hours ago", "-n", "200", "--no-pager", "-o", "short-iso"],
        timeout=6,
    )
    failed_lines: List[str] = []
    accepted_lines: List[str] = []
    attacker_counter: Counter = Counter()

    if rc == 0 and out:
        for line in out.splitlines():
            low = line.lower()
            if any(k in low for k in ("failed ", "invalid user", "connection closed by authenticating", "maximum authentication")):
                failed_lines.append(line)
                for ip in IPV4_RE.findall(line):
                    if not ip.startswith(("127.", "10.", "172.31.", "192.168.")):
                        attacker_counter[ip] += 1
            elif "accepted publickey" in low or "accepted password" in low:
                accepted_lines.append(line)

    top_attackers = [{"ip": ip, "attempts": cnt} for ip, cnt in attacker_counter.most_common(15)]
    return {
        "failed_count_24h": len(failed_lines),
        "recent_failed": failed_lines[-20:],
        "recent_accepted": accepted_lines[-10:],
        "top_attackers": top_attackers,
    }


def _collect_ports() -> List[Dict[str, str]]:
    rc, out = _run(["sudo", "-n", "ss", "-tulpn"], timeout=5)
    ports: List[Dict[str, str]] = []
    if rc == 0 and out:
        for line in out.splitlines()[1:]:
            parts = line.split()
            if len(parts) < 5:
                continue
            proto = parts[0]
            state = parts[1]
            local = parts[4]
            proc = parts[6] if len(parts) > 6 else ""
            if state in ("LISTEN", "UNCONN"):
                ports.append({"proto": proto, "local": local, "process": proc[:80]})
    return ports[:40]


def _collect_monitor_report() -> Dict[str, str]:
    base = Path("/home/ubuntu/vps-security-monitor")
    status_txt = ""
    latest_md = ""
    try:
        if (base / "STATUS.txt").exists():
            status_txt = (base / "STATUS.txt").read_text(errors="ignore").strip()
        if (base / "LATEST_REPORT.md").exists():
            latest_md = (base / "LATEST_REPORT.md").read_text(errors="ignore")[:6000]
    except Exception:
        pass
    return {"status_line": status_txt, "latest_report_md": latest_md}


def _collect_pending_updates() -> int:
    rc, out = _run(["apt", "list", "--upgradable"], timeout=6)
    if rc != 0:
        return 0
    lines = [l for l in out.splitlines() if "/" in l and "Listing" not in l]
    return len(lines)


def _parse_caddy_domains() -> List[Dict[str, str]]:
    caddyfile = Path("/etc/caddy/Caddyfile")
    if not caddyfile.exists():
        return []
    entries: List[Dict[str, str]] = []
    cur_domain: str | None = None
    depth = 0
    targets: List[str] = []

    for raw_line in caddyfile.read_text(errors="ignore").splitlines():
        line = raw_line.strip()
        if not line or line.startswith("#"):
            continue
        if cur_domain is None:
            m = DOMAIN_HEADER_RE.match(line)
            if m:
                cur_domain = m.group(1)
                depth = line.count("{") - line.count("}")
                targets = []
        else:
            if line.startswith("reverse_proxy "):
                targets.append(line.replace("reverse_proxy ", "proxy ").strip())
            elif line.startswith("root * "):
                targets.append(line.replace("root * ", "").strip())
            depth += line.count("{") - line.count("}")
            if depth <= 0:
                summary = " + ".join(dict.fromkeys(targets)) if targets else "Caddy site"
                entries.append({"domain": cur_domain, "target": summary[:64]})
                cur_domain = None
                depth = 0
                targets = []
    return entries


def _probe_single_domain(entry: Dict[str, str]) -> Dict[str, Any]:
    domain = entry["domain"]
    target = entry["target"]
    if domain == "guard.rilah.site":
        return {"domain": domain, "target": target, "status_code": 200, "ok": True}
    rc, out = _run(
        [
            "curl",
            "-ksS",
            "-o",
            "/dev/null",
            "-w",
            "%{http_code}",
            "--max-time",
            "3",
            "--resolve",
            f"{domain}:443:127.0.0.1",
            f"https://{domain}/",
        ],
        timeout=5,
    )
    code = int(out) if (rc == 0 and out.isdigit()) else 0
    return {
        "domain": domain,
        "target": target,
        "status_code": code,
        "ok": 200 <= code < 400,
    }


def _collect_domains() -> List[Dict[str, Any]]:
    now = time.monotonic()
    if now - _DOMAIN_CACHE["ts"] < 30.0 and _DOMAIN_CACHE["items"]:
        return _DOMAIN_CACHE["items"]
    entries = _parse_caddy_domains()
    if not entries:
        return []
    with ThreadPoolExecutor(max_workers=min(8, len(entries))) as ex:
        results = list(ex.map(_probe_single_domain, entries))
    _DOMAIN_CACHE["ts"] = now
    _DOMAIN_CACHE["items"] = results
    return results


def compute_security_score(
    ufw: Dict[str, Any],
    f2b: Dict[str, Any],
    services: Dict[str, Any],
    mem: Dict[str, Any],
    disk: Dict[str, Any],
    ssh: Dict[str, Any],
    pending_updates: int,
) -> Tuple[int, str]:
    score = 100
    if not ufw.get("active"):
        score -= 25
    if not f2b.get("active"):
        score -= 15
    down_sys = [s for s in services.get("system", []) if s["status"] != "active"]
    score -= min(len(down_sys) * 12, 36)
    down_pm2 = [p for p in services.get("pm2", []) if p["status"] != "online"]
    score -= min(len(down_pm2) * 8, 24)
    if mem.get("ram_percent", 0) > 90:
        score -= 10
    if disk.get("disk_percent", 0) > 85:
        score -= 10
    if ssh.get("failed_count_24h", 0) > 50:
        score -= 8
    if pending_updates > 10:
        score -= 5
    score = max(0, min(100, score))
    if score >= 85:
        level = "AMAN"
    elif score >= 60:
        level = "PERHATIAN"
    else:
        level = "KRITIS"
    return score, level


def collect_overview() -> Dict[str, Any]:
    mem = _read_meminfo()
    cpu = _read_load_and_uptime()
    disk = _read_disk()
    services = _collect_services()
    ufw = _collect_ufw()
    f2b = _collect_fail2ban()
    ssh = _collect_ssh_events()
    pending_updates = _collect_pending_updates()
    domains = _collect_domains()
    score, health_status = compute_security_score(ufw, f2b, services, mem, disk, ssh, pending_updates)
    return {
        "hostname": socket.gethostname(),
        "vps_label": os.environ.get("RILAH_GUARD_VPS_LABEL", socket.gethostname()),
        "health_status": health_status,
        "security_score": score,
        "cpu": cpu,
        "memory": mem,
        "disk": disk,
        "ufw": ufw,
        "fail2ban": f2b,
        "ssh_summary": {
            "failed_count_24h": ssh["failed_count_24h"],
            "top_attackers": ssh["top_attackers"][:5],
        },
        "pending_updates": pending_updates,
        "domains": domains,
        "services": services,
    }


def collect_security_events() -> Dict[str, Any]:
    return {
        "ufw": _collect_ufw(),
        "fail2ban": _collect_fail2ban(),
        "ssh": _collect_ssh_events(),
        "ports": _collect_ports(),
        "monitor_report": _collect_monitor_report(),
    }


def build_ai_telemetry_bundle() -> Dict[str, Any]:
    ov = collect_overview()
    ev = collect_security_events()
    return {
        "vps": ov["vps_label"],
        "hostname": ov["hostname"],
        "deterministic_score": ov["security_score"],
        "cpu": ov["cpu"],
        "memory": ov["memory"],
        "disk": ov["disk"],
        "pending_apt_updates": ov["pending_updates"],
        "services": ov["services"],
        "ufw": ev["ufw"],
        "fail2ban": ev["fail2ban"],
        "ssh": {
            "failed_count_24h": ev["ssh"]["failed_count_24h"],
            "top_attackers": ev["ssh"]["top_attackers"],
            "recent_failed_sample": ev["ssh"]["recent_failed"][-10:],
            "recent_accepted": ev["ssh"]["recent_accepted"][-5:],
        },
        "listening_ports": ev["ports"][:25],
    }
