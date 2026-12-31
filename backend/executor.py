import ipaddress
import subprocess
from typing import Optional, Tuple

ALLOWED_SERVICES = {
    "caddy",
    "mariadb",
    "php8.5-fpm",
    "supervisor",
    "fail2ban",
    "bengkelcatat",
    "stationeryiq",
}

ALLOWED_ACTION_TYPES = {
    "ban_ip",
    "unban_ip",
    "restart_service",
    "reload_caddy",
}


def validate_public_ip(raw_ip: str, protect_ip: Optional[str] = None) -> Tuple[bool, str]:
    try:
        addr = ipaddress.ip_address(raw_ip.strip())
    except ValueError:
        return False, f"IP tidak valid: {raw_ip}"

    if (
        addr.is_private
        or addr.is_loopback
        or addr.is_link_local
        or addr.is_multicast
        or addr.is_reserved
        or addr.is_unspecified
    ):
        return False, f"Ditolak demi keamanan: {addr} bukan IP publik."

    if protect_ip and str(addr) == protect_ip.strip():
        return False, f"Ditolak demi keamanan: {addr} adalah IP koneksi Anda saat ini."

    return True, str(addr)


def _run(cmd: list[str], timeout: int = 15) -> Tuple[bool, str]:
    try:
        p = subprocess.run(cmd, capture_output=True, text=True, timeout=timeout, check=False)
        out = ((p.stdout or "") + "\n" + (p.stderr or "")).strip()
        return p.returncode == 0, out or f"exit={p.returncode}"
    except Exception as e:
        return False, str(e)


def execute_action(
    action_type: str,
    target: str,
    protect_ip: Optional[str] = None,
) -> Tuple[bool, str]:
    action_type = (action_type or "").strip()
    target = (target or "").strip()

    if action_type not in ALLOWED_ACTION_TYPES:
        return False, f"Aksi tidak diizinkan oleh guardrail: {action_type}"

    if action_type == "ban_ip":
        ok, ip_or_err = validate_public_ip(target, protect_ip=protect_ip)
        if not ok:
            return False, ip_or_err
        ok1, out1 = _run(["sudo", "-n", "fail2ban-client", "set", "sshd", "banip", ip_or_err])
        ok2, out2 = _run(["sudo", "-n", "ufw", "insert", "1", "deny", "from", ip_or_err, "to", "any", "comment", "rilah-guard"])
        combined = f"fail2ban: {out1} | ufw: {out2}"
        return (ok1 or ok2), combined

    if action_type == "unban_ip":
        try:
            ip_str = str(ipaddress.ip_address(target))
        except ValueError:
            return False, f"IP tidak valid: {target}"
        ok1, out1 = _run(["sudo", "-n", "fail2ban-client", "set", "sshd", "unbanip", ip_str])
        ok2, out2 = _run(["sudo", "-n", "ufw", "delete", "deny", "from", ip_str, "to", "any"])
        return (ok1 or ok2), f"fail2ban: {out1} | ufw: {out2}"

    if action_type == "restart_service":
        if target not in ALLOWED_SERVICES:
            return False, f"Service '{target}' tidak ada dalam allowlist: {sorted(ALLOWED_SERVICES)}"
        return _run(["sudo", "-n", "systemctl", "restart", target], timeout=25)

    if action_type == "reload_caddy":
        ok_val, out_val = _run(
            ["sudo", "-n", "caddy", "validate", "--config", "/etc/caddy/Caddyfile", "--adapter", "caddyfile"],
            timeout=10,
        )
        if not ok_val:
            return False, f"Validasi Caddyfile gagal: {out_val}"
        return _run(["sudo", "-n", "systemctl", "reload", "caddy"], timeout=15)

    return False, "Aksi tidak dikenali."
