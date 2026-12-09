#!/usr/bin/env python3
"""Pré-traite EasyList / EasyPrivacy / liste de Peter Lowe en listes compactes
embarquées dans l'APK (app/src/main/assets/filters).

Format compact (une règle par ligne) :
  h <hôte>     bloque l'hôte et ses sous-domaines
  t <hôte>     idem, uniquement en contexte tiers (third-party)
  x <hôte>     exception (jamais bloqué)
  s <motif>    motif d'URL de script publicitaire ('*' = joker, '|' final = fin d'URL)

La même logique est implémentée en Kotlin (FilterParser) pour les mises à jour
téléchargées depuis l'application.
Usage : python3 tools/build_filters.py <dossier_listes_brutes>
"""
import re, sys, datetime, os

ALLOWED_OPTS = {"third-party", "3p", "script", "image", "stylesheet", "subdocument",
                "xmlhttprequest", "media", "object", "ping", "other", "websocket",
                "font", "important", "all"}
HOST_RE = re.compile(r"^[a-z0-9]([a-z0-9-]*[a-z0-9])?(\.[a-z0-9]([a-z0-9-]*[a-z0-9])?)+$")

def parse(path, out, scripts=False):
    for raw in open(path, encoding="utf-8", errors="ignore"):
        line = raw.strip()
        if not line or line.startswith(("!", "[", "#")) or "##" in line or "#@#" in line or "#?#" in line or "#$#" in line:
            continue
        exc = line.startswith("@@")
        if exc:
            line = line[2:]
        opts = []
        if "$" in line:
            line, o = line.rsplit("$", 1)
            opts = [x.strip().lower() for x in o.split(",") if x.strip()]
        if line.startswith("||"):
            body = line[2:]
            if body.endswith("^|"):
                body = body[:-1]
            if not body.endswith("^"):
                continue
            host = body[:-1].lower()
            if not HOST_RE.match(host):
                continue
            if exc:
                if any(o.startswith("domain=") for o in opts):
                    continue
                if opts and all(o in ("generichide", "elemhide", "ghide", "ehide", "specifichide", "shide") for o in opts):
                    continue
                out.add("x " + host)
                continue
            if any(o not in ALLOWED_OPTS for o in opts):
                continue
            out.add(("t " if ("third-party" in opts or "3p" in opts) else "h ") + host)
        elif scripts and not exc and line[:1] in "-/._&?=":
            if "^" in line or "|" in line[:-1] or "\\" in line or len(line) < 6:
                continue
            if opts:
                if "script" not in opts or any(o.startswith("domain=") or o.startswith("~") for o in opts):
                    continue
            elif ".js" not in line:
                continue
            out.add("s " + line.lower())
        elif not exc and not opts and HOST_RE.match(line.lower()):
            out.add("h " + line.lower())

def write(name, rules, sources):
    os.makedirs("app/src/main/assets/filters", exist_ok=True)
    with open(f"app/src/main/assets/filters/{name}", "w") as f:
        f.write(f"# Poséidon – liste compacte générée le {datetime.date.today()}\n")
        f.write(f"# Sources : {sources}\n")
        for r in sorted(rules):
            f.write(r + "\n")
    print(name, len(rules))

d = sys.argv[1]
ads = set(); parse(f"{d}/easylist.txt", ads); parse(f"{d}/peterlowe.txt", ads)
write("ads.txt", ads, "EasyList (GPLv3 / CC BY-SA 3.0, https://easylist.to), Peter Lowe's ad server list (https://pgl.yoyo.org/adservers/)")
trk = set(); parse(f"{d}/easyprivacy.txt", trk)
write("trackers.txt", trk, "EasyPrivacy (GPLv3 / CC BY-SA 3.0, https://easylist.to)")
scr = set(); parse(f"{d}/easylist.txt", scr, scripts=True)
scr = {r for r in scr if r.startswith("s ")}
write("scripts.txt", scr, "EasyList – règles génériques de scripts publicitaires")
