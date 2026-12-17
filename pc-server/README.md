# Lowkey PC Server (`pc-server/`)

This folder isolates the PC `server.py` launcher and Windows `.exe` packager from the standalone Android app (`android/`) and the root web app assets.

## 1. Run Standalone on PC (for Browser / Desktop)

```bash
python pc-server/run_pc_server.py
```

- Uses an isolated SQLite database under `%LOCALAPPDATA%\LowkeyPCServer\lowkey_taste.db` (Windows) or `~/.local/share/lowkey-pc-server/lowkey_taste.db` (macOS/Linux), so PC server data never overwrites your Android app or repo files.
- Opens `http://127.0.0.1:8000` automatically (pass `--no-browser` to disable).

## 2. Optional: Allow Android App to Connect on Same Wi-Fi

By default, the Android app runs **100% standalone on your phone** (including on-device YouTube search and local preferences). If you want to fetch extra mixes from this PC:

```bash
python pc-server/run_pc_server.py --lan
```

Copy the printed `Optional Android PC URL` (for example `http://192.168.x.x:8000`), open **Settings → PC Server (`server.py` · Optional)** in the Android app, turn the switch **ON**, and tap **Save & Connect**.

## 3. Build Windows `Lowkey.exe`

```bash
pip install pyinstaller
python pc-server/build_exe.py
```

Output executable will be generated at `pc-server/dist/Lowkey.exe`.
