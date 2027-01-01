import argparse
import os
import socket
import sys
import threading
import webbrowser
from pathlib import Path


def resolve_runtime_paths():
    if getattr(sys, "frozen", False) and hasattr(sys, "_MEIPASS"):
        static_root = Path(sys._MEIPASS)
    else:
        static_root = Path(__file__).resolve().parent.parent

    if os.name == "nt":
        base_data = Path(os.environ.get("LOCALAPPDATA") or Path.home() / "AppData" / "Local") / "LowkeyPCServer"
    else:
        base_data = Path(os.environ.get("XDG_DATA_HOME") or Path.home() / ".local" / "share") / "lowkey-pc-server"
    return static_root, base_data / "lowkey_taste.db"


def detect_lan_ip():
    sock = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
    try:
        sock.connect(("8.8.8.8", 80))
        return sock.getsockname()[0]
    except OSError:
        return "127.0.0.1"
    finally:
        sock.close()


def pick_available_port(host: str, preferred: int) -> int:
    for port in [preferred, 0]:
        with socket.socket(socket.AF_INET, socket.SOCK_STREAM) as probe:
            try:
                probe.bind((host, port))
                return int(probe.getsockname()[1])
            except OSError:
                continue
    return preferred


def main():
    parser = argparse.ArgumentParser(description="Run Lowkey PC server.py separately from Android standalone mode.")
    parser.add_argument("--lan", action="store_true", help="Bind to 0.0.0.0 so Android devices on the same Wi-Fi can connect.")
    parser.add_argument("--port", type=int, default=8000, help="Port to listen on (default: 8000).")
    parser.add_argument("--no-browser", action="store_true", help="Do not automatically open the web UI in your browser.")
    parser.add_argument("--db-path", default="", help="Optional custom SQLite database path for PC server data.")
    args = parser.parse_args()

    static_root, default_db_path = resolve_runtime_paths()
    db_path = Path(args.db_path) if args.db_path else default_db_path
    db_path.parent.mkdir(parents=True, exist_ok=True)

    bind_host = "0.0.0.0" if args.lan else "127.0.0.1"
    chosen_port = pick_available_port(bind_host, args.port)

    os.environ["LOWKEY_HOST"] = bind_host
    os.environ["LOWKEY_PORT"] = str(chosen_port)
    os.environ["LOWKEY_STATIC_DIR"] = str(static_root)
    os.environ["LOWKEY_DB_PATH"] = str(db_path)

    if str(static_root) not in sys.path:
        sys.path.insert(0, str(static_root))

    import server  # noqa: E402

    local_url = f"http://127.0.0.1:{chosen_port}"
    print(f"Lowkey PC Server static root: {static_root}", flush=True)
    print(f"Lowkey PC Server database:    {db_path}", flush=True)
    print(f"Open locally on PC:           {local_url}", flush=True)
    if args.lan:
        lan_ip = detect_lan_ip()
        print(f"Optional Web LAN URL:         http://{lan_ip}:{chosen_port}", flush=True)
        print("Android USB PC sync (HTTPS-safe): adb reverse tcp:{0} tcp:{0}  ->  http://127.0.0.1:{0}".format(chosen_port), flush=True)

    if not args.no_browser:
        threading.Timer(0.9, lambda: webbrowser.open(local_url)).start()

    httpd = server.ThreadingHTTPServer((bind_host, chosen_port), server.LowkeyHandler)
    try:
        httpd.serve_forever()
    except KeyboardInterrupt:
        pass
    finally:
        httpd.server_close()


if __name__ == "__main__":
    main()
