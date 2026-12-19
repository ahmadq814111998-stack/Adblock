#!/usr/bin/env python3
"""Second step of a release: point version.json at the APK of an already-pushed commit.

Release = 2 pushes:
  1) commit + push the code and the new APK (version.json still says the OLD version,
     so phones don't see the update before the file is on GitHub);
  2) python3 pin_update.py <versionCode> <versionName> "<Arabic notes or ''>"  → commit + push.

The "apk" link is pinned to the commit SHA (raw.githubusercontent.com/<owner>/<repo>/<sha>/...),
so it is never served stale by GitHub's 5-minute CDN cache. "mirrors" adds jsDelivr (another CDN)
when the APK is under its 20 MB limit. Old app versions only read "apk", so they still work.
"""
import json, os, subprocess, sys

CFG = {  # repo folder name → (owner/repo, apk path in repo, version.json files)
    "adblock":         ("ahmadq814111998-stack/adblock", "updates/Mane3.apk", ["updates/version.json"]),
    "quran-app":       ("ahmadq814111998-stack/quran-app", "updates/Zad.apk", ["updates/version.json", "version.json"]),
    "hassala-updates": ("ahmadq814111998-stack/hassala-updates", "Hassala.apk", ["version.json"]),
}

def main():
    root = subprocess.check_output(["git", "rev-parse", "--show-toplevel"], text=True).strip()
    name = os.path.basename(root)
    repo, apk, files = CFG[name]
    code, vname = int(sys.argv[1]), sys.argv[2]
    notes = sys.argv[3] if len(sys.argv) > 3 else ""
    sha = subprocess.check_output(["git", "-C", root, "rev-parse", "HEAD"], text=True).strip()
    # the APK must already be in that commit and pushed
    subprocess.check_call(["git", "-C", root, "cat-file", "-e", f"{sha}:{apk}"])
    remote = subprocess.check_output(["git", "-C", root, "ls-remote", "origin", "refs/heads/main"], text=True).split()[0]
    assert remote == sha, f"push commit {sha[:8]} first (origin/main is {remote[:8]})"
    o = {"versionCode": code, "versionName": vname}
    if notes:
        o["notes"] = notes
    o["apk"] = f"https://raw.githubusercontent.com/{repo}/{sha}/{apk}"
    mirrors = []
    if os.path.getsize(os.path.join(root, apk)) < 19_000_000:
        mirrors.append(f"https://cdn.jsdelivr.net/gh/{repo}@{sha}/{apk}")
    mirrors.append(f"https://raw.githubusercontent.com/{repo}/main/{apk}")
    o["mirrors"] = mirrors
    for f in files:
        with open(os.path.join(root, f), "w", encoding="utf-8") as fh:
            json.dump(o, fh, ensure_ascii=False, indent=1)
    print(json.dumps(o, ensure_ascii=False, indent=1))

if __name__ == "__main__":
    main()
