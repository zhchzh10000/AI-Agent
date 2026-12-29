"""Prepare the local Compose environment and admin account for an empty database."""
import base64
import getpass
import os
from pathlib import Path
import secrets

import bcrypt


def configure(root):
    env = root / ".env"
    sql = root / "init" / "08-admin.sql"
    if env.exists() or sql.exists():
        raise SystemExit("已有 .env 或 init/08-admin.sql，未覆盖。已有数据库请保留原配置。")
    password = getpass.getpass("设置 admin 密码（12–20 位可见 ASCII 字符，不含空格）: ")
    if not (12 <= len(password) <= 20 and all("!" <= ch <= "~" for ch in password)):
        raise SystemExit("密码格式不符合要求。")
    if password != getpass.getpass("再次输入 admin 密码: "):
        raise SystemExit("两次输入不一致。")
    hashed = bcrypt.hashpw(password.encode(), bcrypt.gensalt(rounds=12, prefix=b"2a")).decode()
    values = {k: secrets.token_hex(24) for k in (
        "DB_PASSWORD", "DB_ROOT_PASSWORD", "REDIS_PASSWORD", "DRUID_LOGIN_PASSWORD"
    )}
    values["WANJI_AGENT_MCP_MASTER_KEY"] = base64.b64encode(secrets.token_bytes(32)).decode()
    values["TOKEN_SECRET"] = base64.b64encode(secrets.token_bytes(64)).decode()
    lines = []
    for line in (root / ".env.example").read_text(encoding="utf-8").splitlines():
        key = line.partition("=")[0]
        lines.append(key + "=" + values.pop(key) if key in values else line)
    if values:
        raise SystemExit("配置模板缺少 " + ", ".join(values))
    # MySQL reads the mounted SQL as its container user. Keep the plaintext .env private.
    with open(env, "x", encoding="utf-8", newline="\n",
                  opener=lambda path, flags: os.open(path, flags, 0o600)) as out:
        out.write("\n".join(lines) + "\n")
    with sql.open("x", encoding="utf-8", newline="\n") as out:
        out.write(f"UPDATE sys_user SET password='{hashed}', pwd_update_date=NULL "
                  "WHERE user_name='admin' AND password='!locked-until-local-init!';\n")
    print("已生成 .env 和 init/08-admin.sql。请妥善备份，切勿提交。")


if __name__ == "__main__":
    configure(Path(__file__).resolve().parent)
