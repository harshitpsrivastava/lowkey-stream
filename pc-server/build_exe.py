import os
import subprocess
import sys
from pathlib import Path


def main():
    pc_dir = Path(__file__).resolve().parent
    repo_root = pc_dir.parent
    sep = ";" if os.name == "nt" else ":"

    data_items = [
        ("index.html", "."),
        ("styles.css", "."),
        ("app.js", "."),
        ("manifest.webmanifest", "."),
        ("service-worker.js", "."),
        ("app-icon.svg", "."),
        ("server.py", "."),
        ("src", "src"),
    ]

    cmd = [
        sys.executable,
        "-m",
        "PyInstaller",
        "--noconfirm",
        "--clean",
        "--onefile",
        "--name",
        "Lowkey",
        "--distpath",
        str(pc_dir / "dist"),
        "--workpath",
        str(pc_dir / "build"),
        "--specpath",
        str(pc_dir),
        "--paths",
        str(repo_root),
    ]
    for src_rel, dest in data_items:
        cmd.extend(["--add-data", f"{repo_root / src_rel}{sep}{dest}"])
    cmd.append(str(pc_dir / "run_pc_server.py"))

    print("Running:", " ".join(cmd), flush=True)
    subprocess.run(cmd, check=True)
    print(f"Built executable in: {pc_dir / 'dist'}", flush=True)


if __name__ == "__main__":
    main()
