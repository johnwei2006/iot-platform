#!/usr/bin/env python3
"""上传部署包到服务器并执行 install.sh 完成安装启动。

用法（密码通过环境变量注入，不写入命令行/文件）：
  REMOTE_SSH_PASSWORD=<密码> python deploy/remote-install.py \
      [--host 47.105.61.204] [--user root] \
      [--bundle deploy/dist/iot-platform-bundle-xxxx.tar.gz] \
      [--remote-dir /root] [--env deploy/.env] [--skip-upload]

流程：SFTP 上传 bundle → 校验 JDK17/nginx/openssl → 解压 → 运行 install.sh →
检查 systemd 服务状态与端口。
"""
import argparse
import os
import sys
import time

import paramiko


def log(msg: str) -> None:
    print(f"[remote-install {time.strftime('%H:%M:%S')}] {msg}", flush=True)


def read_env_value(path: str, key: str, default: str = "") -> str:
    """Read one simple KEY=VALUE entry without executing/expanding the env file."""
    try:
        with open(path, "r", encoding="utf-8") as fh:
            for line in fh:
                line = line.strip()
                if line.startswith(f"{key}="):
                    return line.split("=", 1)[1].strip().strip('"').strip("'")
    except OSError:
        pass
    return default


def connect(host: str, user: str, password: str) -> paramiko.SSHClient:
    client = paramiko.SSHClient()
    client.set_missing_host_key_policy(paramiko.AutoAddPolicy())
    client.connect(host, username=user, password=password, timeout=15, banner_timeout=15)
    return client


def run(client: paramiko.SSHClient, cmd: str, timeout: int = 600) -> int:
    log(f"$ {cmd}")
    transport = client.get_transport()
    chan = transport.open_session()
    chan.settimeout(timeout)
    chan.get_pty()
    chan.exec_command(cmd)
    while True:
        if chan.recv_ready():
            sys.stdout.write(chan.recv(8192).decode("utf-8", "replace"))
            sys.stdout.flush()
        if chan.exit_status_ready() and not chan.recv_ready():
            break
        time.sleep(0.2)
    while chan.recv_ready():
        sys.stdout.write(chan.recv(8192).decode("utf-8", "replace"))
    code = chan.recv_exit_status()
    log(f"exit={code}")
    return code


def upload(client: paramiko.SSHClient, local: str, remote: str) -> None:
    sftp = client.open_sftp()
    size = os.path.getsize(local)
    done = [0]
    last_pct = [-1]

    def sent(n: int, total: int) -> None:
        done[0] = n
        pct = int(n * 100 / max(total, 1))
        if pct != last_pct[0] and pct % 5 == 0:
            last_pct[0] = pct
            log(f"upload {pct}% ({n // 1048576}/{total // 1048576} MB)")

    log(f"upload {local} -> {remote} ({size // 1048576} MB)")
    t0 = time.time()
    sftp.put(local, remote, callback=sent)
    log(f"upload done in {time.time() - t0:.0f}s")
    sftp.close()


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--host", default="47.105.61.204")
    ap.add_argument("--user", default="root")
    ap.add_argument("--bundle", required=True)
    ap.add_argument("--remote-dir", default="/root")
    ap.add_argument("--env", default="deploy/.env", help="bundle 内相对路径的 env 文件")
    ap.add_argument("--skip-upload", action="store_true")
    args = ap.parse_args()

    password = os.environ.get("REMOTE_SSH_PASSWORD")
    if not password:
        print("REMOTE_SSH_PASSWORD is not set" , file=sys.stderr)
        return 2
    if not os.path.isfile(args.bundle):
        print(f"bundle not found: {args.bundle}", file=sys.stderr)
        return 2

    client = connect(args.host, args.user, password)
    try:
        name = os.path.basename(args.bundle)
        remote_bundle = f"{args.remote_dir}/{name}"
        if not args.skip_upload:
            upload(client, args.bundle, remote_bundle)
        else:
            log(f"skip upload, using existing {remote_bundle}")

        java_bin = read_env_value(args.env, "JAVA_BIN", "/usr/bin/java")
        rc = run(client, f"{java_bin} -version 2>&1 | head -1; command -v nginx; command -v openssl", 60)
        if rc != 0:
            log("environment check failed")
            return rc

        bundle_dir = f"{args.remote_dir}/iot-platform-bundle"
        # 目标服务器已自带 JDK17；只校验 env 中指定的路径，不再自动安装/替换系统 Java。
        rc = run(client, f"test -x {java_bin} || {{ echo 'JAVA_BIN not found: {java_bin}' >&2; exit 1; }}", 60)
        if rc != 0:
            log("failed to find configured JDK 17 on server")
            return rc

        rc = run(client, f"cd {args.remote_dir} && rm -rf iot-platform-bundle && tar -xzf {name}", 300)
        if rc != 0:
            return rc
        # Windows 下编辑的脚本/配置可能是 CRLF，统一转 LF 后再执行
        rc = run(client, f"find {bundle_dir}/deploy -type f -exec sed -i 's/\\r$//' {{}} + && "
                         f"chmod +x {bundle_dir}/deploy/install.sh && "
                         f"{bundle_dir}/deploy/install.sh {bundle_dir}/{args.env}", 900)
        if rc != 0:
            return rc

        run(client, "systemctl is-active auth-service admin-service platform-java proxytcp gatewaymock", 60)
        # iot-ai 为可选组件：未安装时 systemctl 返回非零，这里只汇报不中断
        run(client, "systemctl is-active iot-ai 2>/dev/null || echo 'iot-ai: not installed (optional)'", 60)
        run(client, "ss -lntp | grep -E ':(18080|9000|9001|9002|9010|8010|19530|50001)\\b' || true", 60)
        log("all done")
        return 0
    finally:
        client.close()


if __name__ == "__main__":
    sys.exit(main())
