#!/usr/bin/env python3
"""
ZAYA key tool (shudhu tumi chalabe, app e dukbe na)

  python zaya_keys.py gen 100            # 100 ta key banay, keys_*.txt (tomar jonno) + keys_*.json
  python zaya_keys.py gen 100 --days 3 --upload   # banay ar sathe sathei Firebase e upload kore
  python zaya_keys.py upload keys_XXXX.json       # age banano key upload
  python zaya_keys.py custom ZAYAN --days 0 --multi --upload   # nijer nam er unlimited key
  python zaya_keys.py status                      # kon key unused / used / expired
  python zaya_keys.py revoke ZAYA-XXXX-XXXX-XXXX  # key batil

Upload/status/revoke er jonno admin_config.json lagbe (admin_config.example.json dekho)
ar:  pip install google-auth requests
"""
import argparse, json, os, secrets, sys, time
from datetime import datetime, timezone

ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"   # 0/O, 1/I nei, jate bhul na hoy
HERE = os.path.dirname(os.path.abspath(__file__))


def make_key(prefix="ZAYA"):
    g = lambda: "".join(secrets.choice(ALPHABET) for _ in range(4))
    return f"{prefix}-{g()}-{g()}-{g()}"


def cmd_gen(a):
    keys = set()
    while len(keys) < a.count:
        keys.add(make_key(a.prefix))
    keys = sorted(keys)
    stamp = datetime.now().strftime("%Y%m%d_%H%M%S")
    txt = os.path.join(a.out, f"keys_{stamp}.txt")
    js = os.path.join(a.out, f"keys_{stamp}.json")
    os.makedirs(a.out, exist_ok=True)
    with open(txt, "w") as f:
        f.write("\n".join(keys) + "\n")
    with open(js, "w") as f:
        json.dump({k: ({"days": a.days, "multi": True} if a.multi else {"days": a.days}) for k in keys}, f, indent=1)
    print(f"{len(keys)} ta key ({a.days} din) banano hoyeche:\n  {txt}\n  {js}")
    if a.upload:
        upload(js)
    else:
        print("Firebase e upload korte:  python zaya_keys.py upload", js)


def cmd_custom(a):
    key = a.name.strip().upper()
    data = {"days": a.days}
    if a.multi:
        data["multi"] = True
    os.makedirs(a.out, exist_ok=True)
    js = os.path.join(a.out, f"custom_{key}.json")
    json.dump({key: data}, open(js, "w"), indent=1)
    print(f"{key}: {data}  ->  {js}")
    if a.upload:
        upload(js)


# ---------- Firebase admin (service account) ----------
def cfg():
    p = os.path.join(HERE, "admin_config.json")
    if not os.path.exists(p):
        sys.exit("admin_config.json nei. admin_config.example.json copy kore bhore nao.")
    c = json.load(open(p))
    sa = c["service_account"]
    if not os.path.isabs(sa):
        sa = os.path.join(HERE, sa)
    return c["db_url"].rstrip("/"), sa


def session():
    import requests
    from google.oauth2 import service_account
    from google.auth.transport.requests import Request
    db, sa = cfg()
    creds = service_account.Credentials.from_service_account_file(
        sa, scopes=["https://www.googleapis.com/auth/firebase.database",
                    "https://www.googleapis.com/auth/userinfo.email"])
    creds.refresh(Request())
    s = requests.Session()
    s.headers["Authorization"] = f"Bearer {creds.token}"
    return s, db


def upload(path):
    new = json.load(open(path))
    s, db = session()
    r = s.get(f"{db}/keys.json", params={"shallow": "true"}, timeout=30)
    r.raise_for_status()
    clash = set(r.json() or {}) & set(new)
    if clash:
        sys.exit(f"{len(clash)} ta key age theke ache, upload bondho: {sorted(clash)[:3]}...")
    r = s.patch(f"{db}/keys.json", json=new, timeout=60)
    r.raise_for_status()
    print(f"Upload hoyeche: {len(new)} ta key")


def cmd_status(a):
    s, db = session()
    r = s.get(f"{db}/keys.json", timeout=60)
    r.raise_for_status()
    data = r.json() or {}
    now = time.time() * 1000
    unused = used = expired = 0
    rows = []
    for k, v in sorted(data.items()):
        if "device" not in v:
            unused += 1
            if a.all: rows.append((k, "UNUSED", ""))
            continue
        exp = v["activatedAt"] + v["days"] * 86400000
        if exp <= now:
            expired += 1
            st, left = "EXPIRED", ""
        else:
            used += 1
            st, left = "ACTIVE", f"{(exp-now)/3600000:.1f}h baki"
        rows.append((k, st, f"{left} device={v['device'][:6]}.."))
    for r_ in rows:
        print("  ".join(r_))
    print(f"\nMot {len(data)} | unused {unused} | active {used} | expired {expired}")


def cmd_revoke(a):
    s, db = session()
    s.delete(f"{db}/keys/{a.key.upper()}.json", timeout=30).raise_for_status()
    print("Batil kora hoyeche (app khola/5 min er moddhe lock hoye jabe)")


if __name__ == "__main__":
    p = argparse.ArgumentParser()
    sp = p.add_subparsers(dest="c", required=True)
    g = sp.add_parser("gen"); g.add_argument("count", type=int)
    g.add_argument("--days", type=int, default=3); g.add_argument("--prefix", default="ZAYA")
    g.add_argument("--multi", action="store_true", help="jotogulo phone e cholbe, meyad prothom use theke")
    g.add_argument("--out", default=os.path.join(HERE, "generated")); g.add_argument("--upload", action="store_true")
    g.set_defaults(f=cmd_gen)
    c_ = sp.add_parser("custom"); c_.add_argument("name")
    c_.add_argument("--days", type=int, default=0, help="0 = meyad nei")
    c_.add_argument("--multi", action="store_true", help="jotogulo phone e cholbe")
    c_.add_argument("--out", default=os.path.join(HERE, "generated")); c_.add_argument("--upload", action="store_true")
    c_.set_defaults(f=cmd_custom)
    u = sp.add_parser("upload"); u.add_argument("file"); u.set_defaults(f=lambda a: upload(a.file))
    s_ = sp.add_parser("status"); s_.add_argument("--all", action="store_true"); s_.set_defaults(f=cmd_status)
    r = sp.add_parser("revoke"); r.add_argument("key"); r.set_defaults(f=cmd_revoke)
    a = p.parse_args(); a.f(a)
