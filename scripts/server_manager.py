#!/usr/bin/env python3
"""
server_manager.py
Starts/stops the Railway Concession System (Spring Boot backend + Vite
frontend) on Windows. Run from Command Prompt:

    python server_manager.py start
    python server_manager.py stop
    python server_manager.py status
    python server_manager.py restart

No Git Bash / WSL required - pure Python + Windows commands.
"""

import argparse
import os
import socket
import subprocess
import sys
import time
from pathlib import Path

# ======================================================================
# CONFIG - edit these to match your machine
# ======================================================================
PROJECT_DIR = Path(r"C:\RCS\rcs")                      # <-- path to the "rcs" folder
JAR_NAME = "concession-system-0.0.1-SNAPSHOT.jar"
BACKEND_PORT = 8181

FRONTEND_DIR = PROJECT_DIR / "railway-concession-frontend"
FRONTEND_PORT = 5173

CHECK_MYSQL = True
MYSQL_SERVICE_NAME = "MySQL80"                          # <-- run `net start` in cmd to find your service name

# ======================================================================
LOG_DIR = PROJECT_DIR / "logs"
PID_DIR = PROJECT_DIR / "run"
LOG_DIR.mkdir(parents=True, exist_ok=True)
PID_DIR.mkdir(parents=True, exist_ok=True)

BACKEND_LOG = LOG_DIR / "backend.log"
FRONTEND_LOG = LOG_DIR / "frontend.log"
BACKEND_PID_FILE = PID_DIR / "backend.pid"
FRONTEND_PID_FILE = PID_DIR / "frontend.pid"

CREATE_NEW_PROCESS_GROUP = 0x00000200


def log(msg: str):
    ts = time.strftime("%Y-%m-%d %H:%M:%S")
    print(f"[{ts}] {msg}")


def pid_is_running(pid: int) -> bool:
    result = subprocess.run(
        ["tasklist", "/FI", f"PID eq {pid}"],
        capture_output=True, text=True
    )
    return str(pid) in result.stdout


def read_pid(pid_file: Path):
    if pid_file.exists():
        try:
            return int(pid_file.read_text().strip())
        except ValueError:
            return None
    return None


def port_is_open(port: int, host: str = "127.0.0.1") -> bool:
    with socket.socket(socket.AF_INET, socket.SOCK_STREAM) as s:
        s.settimeout(1)
        return s.connect_ex((host, port)) == 0


def kill_pid_tree(pid: int):
    subprocess.run(
        ["taskkill", "/PID", str(pid), "/T", "/F"],
        capture_output=True, text=True
    )


def mysql_running() -> bool:
    result = subprocess.run(["net", "start"], capture_output=True, text=True)
    return MYSQL_SERVICE_NAME.lower() in result.stdout.lower()


def ensure_mysql():
    if not CHECK_MYSQL:
        return
    log(f"Checking MySQL service ({MYSQL_SERVICE_NAME})...")
    if mysql_running():
        log("MySQL already running.")
        return
    log("MySQL not running, attempting to start it (needs admin rights)...")
    result = subprocess.run(
        ["net", "start", MYSQL_SERVICE_NAME],
        capture_output=True, text=True
    )
    if result.returncode == 0:
        log("MySQL started.")
    else:
        log(f"WARNING: could not start MySQL automatically: {result.stdout.strip()} {result.stderr.strip()}")
        log("You may need to run this script as Administrator, or start MySQL manually.")
    time.sleep(5)


def start_backend():
    pid = read_pid(BACKEND_PID_FILE)
    if pid and pid_is_running(pid):
        log(f"Backend already running (PID {pid}). Skipping.")
        return

    jar_path = PROJECT_DIR / "target" / JAR_NAME
    if not jar_path.exists():
        log(f"ERROR: jar not found at {jar_path}")
        sys.exit(1)

    log(f"Starting backend on port {BACKEND_PORT}...")
    with open(BACKEND_LOG, "ab") as logfile:
        proc = subprocess.Popen(
            ["java", "-jar", str(jar_path)],
            cwd=str(PROJECT_DIR),
            stdout=logfile,
            stderr=subprocess.STDOUT,
            creationflags=CREATE_NEW_PROCESS_GROUP,
        )
    BACKEND_PID_FILE.write_text(str(proc.pid))
    log(f"Backend started with PID {proc.pid}. Log: {BACKEND_LOG}")


def wait_for_backend(timeout_sec=60):
    log(f"Waiting for backend to become ready on port {BACKEND_PORT}...")
    waited = 0
    while waited < timeout_sec:
        if port_is_open(BACKEND_PORT):
            log("Backend is up.")
            return
        time.sleep(2)
        waited += 2
    log(f"WARNING: backend did not come up after {timeout_sec}s, continuing anyway.")


def start_frontend():
    pid = read_pid(FRONTEND_PID_FILE)
    if pid and pid_is_running(pid):
        log(f"Frontend already running (PID {pid}). Skipping.")
        return

    if not FRONTEND_DIR.exists():
        log(f"ERROR: frontend dir not found at {FRONTEND_DIR}")
        sys.exit(1)

    log(f"Starting frontend on port {FRONTEND_PORT}...")
    with open(FRONTEND_LOG, "ab") as logfile:
        # shell=True needed on Windows to resolve npm.cmd; /T on stop will
        # kill the whole tree (cmd -> npm -> node/vite) started from this PID.
        proc = subprocess.Popen(
            "npm run start",
            cwd=str(FRONTEND_DIR),
            stdout=logfile,
            stderr=subprocess.STDOUT,
            shell=True,
            creationflags=CREATE_NEW_PROCESS_GROUP,
        )
    FRONTEND_PID_FILE.write_text(str(proc.pid))
    log(f"Frontend started with PID {proc.pid}. Log: {FRONTEND_LOG}")


def cmd_start():
    ensure_mysql()
    start_backend()
    wait_for_backend()
    start_frontend()
    log(f"Done. Backend: http://localhost:{BACKEND_PORT}/api  "
        f"Frontend: http://localhost:{FRONTEND_PORT}")


def stop_one(name: str, pid_file: Path):
    pid = read_pid(pid_file)
    if pid is None:
        log(f"{name} has no PID file, nothing to stop.")
        return
    if pid_is_running(pid):
        log(f"Stopping {name} (PID {pid}, killing process tree)...")
        kill_pid_tree(pid)
        log(f"{name} stopped.")
    else:
        log(f"{name} not running (stale PID file).")
    pid_file.unlink(missing_ok=True)


def cmd_stop():
    stop_one("Frontend", FRONTEND_PID_FILE)
    stop_one("Backend", BACKEND_PID_FILE)
    log("Done.")


def cmd_status():
    for name, pid_file, port in [
        ("Backend", BACKEND_PID_FILE, BACKEND_PORT),
        ("Frontend", FRONTEND_PID_FILE, FRONTEND_PORT),
    ]:
        pid = read_pid(pid_file)
        running = pid is not None and pid_is_running(pid)
        state = f"RUNNING (PID {pid})" if running else "STOPPED"
        port_state = "OPEN" if port_is_open(port) else "CLOSED"
        log(f"{name}: {state}  |  port {port}: {port_state}")


def main():
    parser = argparse.ArgumentParser(description="Manage the Railway Concession System server.")
    parser.add_argument("action", choices=["start", "stop", "restart", "status"])
    args = parser.parse_args()

    if args.action == "start":
        cmd_start()
    elif args.action == "stop":
        cmd_stop()
    elif args.action == "restart":
        cmd_stop()
        time.sleep(2)
        cmd_start()
    elif args.action == "status":
        cmd_status()


if __name__ == "__main__":
    main()