import json
import os
import re
import sys
import urllib.request

UBO = "https://ublockorigin.github.io/uAssets/filters/"
LISTS = [
    ("a", "https://easylist.to/easylist/easylist.txt"),
    ("t", "https://easylist.to/easylist/easyprivacy.txt"),
    ("a", UBO + "filters.txt"),
    ("a", UBO + "filters-2020.txt"),
    ("a", UBO + "filters-2021.txt"),
    ("a", UBO + "filters-2022.txt"),
    ("a", UBO + "filters-2023.txt"),
    ("a", UBO + "filters-2024.txt"),
    ("a", UBO + "filters-2025.txt"),
    ("a", UBO + "filters-2026.txt"),
    ("a", UBO + "filters-mobile.txt"),
    ("a", UBO + "badware.txt"),
    ("a", UBO + "quick-fixes.txt"),
    ("t", UBO + "privacy.txt"),
    ("a", UBO + "unbreak.txt"),
]
LOCAL = [("a", "extra-filters.txt"), ("t", "heavy-filters.txt"), ("t", "privacy-filters.txt")]

ENV = {"env_chromium": True, "env_mobile": True, "cap_user_stylesheet": True}

TYPES = {
    "script": "script", "image": "image", "stylesheet": "stylesheet", "css": "stylesheet",
    "xmlhttprequest": "xhr", "xhr": "xhr", "subdocument": "frame", "frame": "frame",
    "media": "media", "font": "font", "object": "other", "ping": "ping", "beacon": "ping",
    "websocket": "websocket", "other": "other", "fetch": "xhr",
}
PARTY = {"third-party": "3", "3p": "3", "strict3p": "3", "~third-party": "1", "first-party": "1", "1p": "1", "strict1p": "1", "~first-party": "3"}
SKIP = {"removeparam", "urlskip", "csp", "replace", "uritransform", "urltransform", "permissions", "header", "method",
        "ipaddress", "cname", "rewrite", "redirect-rule", "empty", "mp4", "inline-script", "inline-font", "genericblock",
        "content", "extension", "webrtc", "elemhide", "ehide", "specifichide", "shide", "1p-strict", "network", "jsinject",
        "stealth", "cookie", "hls", "jsonprune", "app", "referrerpolicy", "cosmetic", "urlblock", "egrep"}
KNOWN = set(TYPES) | set(k.lstrip("~") for k in PARTY) | {"domain", "from", "to", "denyallow", "important", "popup", "popunder",
        "document", "doc", "all", "generichide", "ghide", "elemhide", "ehide", "redirect", "match-case", "reason", "badfilter"}
PROCEDURAL = re.compile(r":(has-text|upward|xpath|matches-css|matches-css-before|matches-css-after|min-text-length|remove|remove-attr|remove-class|watch-attr|others|matches-path|matches-attr|matches-prop|matches-media|-abp-|contains|if|if-not|nth-ancestor|properties|matches-property)\b|^\^")
ALIAS = {
    "aopr": "abort-on-property-read", "aopw": "abort-on-property-write", "set": "set-constant",
    "acs": "abort-current-script", "acis": "abort-current-script", "abort-current-inline-script": "abort-current-script",
    "aeld": "addEventListener-defuser", "prevent-addEventListener": "addEventListener-defuser",
    "nostif": "no-setTimeout-if", "prevent-setTimeout": "no-setTimeout-if", "setTimeout-defuser": "no-setTimeout-if",
    "nosiif": "no-setInterval-if", "prevent-setInterval": "no-setInterval-if", "setInterval-defuser": "no-setInterval-if",
    "nowoif": "no-window-open-if", "prevent-window-open": "no-window-open-if", "window.open-defuser": "no-window-open-if",
    "urlskip": "href-sanitizer", "set-local-storage-item": "set-local-storage-item",
    "no-xhr-if": "no-xhr-if", "prevent-xhr": "no-xhr-if", "no-fetch-if": "no-fetch-if", "prevent-fetch": "no-fetch-if",
    "rmnt": "remove-node-text", "rpnt": "replace-node-text", "trusted-rpnt": "replace-node-text", "trusted-replace-node-text": "replace-node-text",
    "nano-sib": "nano-setInterval-booster", "nano-stb": "nano-setTimeout-booster",
    "adjust-setInterval": "nano-setInterval-booster", "adjust-setTimeout": "nano-setTimeout-booster",
    "cookie-remover": "remove-cookie", "nowebrtc": "nowebrtc", "ra": "remove-attr", "rc": "remove-class",
    "aost": "abort-on-stack-trace", "noeval": "noeval", "noeval-if": "noeval-if", "prevent-eval-if": "noeval-if",
    "popads-dummy": "popads-dummy", "popads.net": "popads-dummy", "nofab": "fuckadblock-defuser",
    "fuckadblock.js-3.2.0": "fuckadblock-defuser", "set-cookie": "set-cookie", "trusted-set-cookie": "set-cookie",
    "set-session-storage-item": "set-session-storage-item", "refresh-defuser": "refresh-defuser",
    "json-prune": "json-prune", "href-sanitizer": "href-sanitizer", "remove-node-text": "remove-node-text",
    "set-attr": "set-attr", "trusted-set-attr": "set-attr", "prevent-refresh": "refresh-defuser",
    "trusted-set-local-storage-item": "set-local-storage-item", "nano-setInterval-booster": "nano-setInterval-booster",
    "nano-setTimeout-booster": "nano-setTimeout-booster", "remove-attr": "remove-attr", "remove-class": "remove-class",
    "abort-on-property-read": "abort-on-property-read", "abort-on-property-write": "abort-on-property-write",
    "set-constant": "set-constant", "abort-current-script": "abort-current-script", "addEventListener-defuser": "addEventListener-defuser",
    "no-setTimeout-if": "no-setTimeout-if", "no-setInterval-if": "no-setInterval-if", "no-window-open-if": "no-window-open-if",
    "abort-on-stack-trace": "abort-on-stack-trace", "remove-cookie": "remove-cookie", "replace-node-text": "replace-node-text",
}


def fetch(url):
    req = urllib.request.Request(url, headers={"User-Agent": "Mozilla/5.0"})
    return urllib.request.urlopen(req, timeout=60).read().decode("utf-8", "replace")


def directive(expr):
    expr = expr.strip()
    for part in re.split(r"\|\|", expr):
        ok = True
        for term in re.split(r"&&", part):
            term = term.strip().strip("()").strip()
            neg = term.startswith("!")
            name = term.lstrip("!").strip()
            if ENV.get(name, False) == neg:
                ok = False
        if ok:
            return True
    return False


def lines(text, base, depth=0):
    stack = []
    for raw in text.splitlines():
        line = raw.strip()
        if line.startswith("!#if "):
            stack.append(directive(line[5:]))
            continue
        if line.startswith("!#else"):
            if stack:
                stack[-1] = not stack[-1]
            continue
        if line.startswith("!#endif"):
            if stack:
                stack.pop()
            continue
        if not all(stack):
            continue
        if line.startswith("!#include ") and depth < 2 and base:
            name = line[10:].strip()
            try:
                yield from lines(fetch(base + name), base, depth + 1)
            except Exception:
                pass
            continue
        if not line or line[0] in "![":
            continue
        yield line


def split_domains(value, sep):
    yes, no = [], []
    for d in value.split(sep):
        d = d.strip().lower()
        if not d:
            continue
        (no if d.startswith("~") else yes).append(d.lstrip("~"))
    return yes, no


def network(line, cat):
    action = "b"
    if line.startswith("@@"):
        action = "e"
        line = line[2:]
    pattern, opts = line, ""
    i = len(line)
    while True:
        i = line.rfind("$", 0, i)
        if i < 0:
            break
        m = re.match(r"^~?([a-z0-9-]+)(=|,|$)", line[i + 1:])
        if m and (m.group(1) in KNOWN or m.group(1) in SKIP):
            pattern, opts = line[:i], line[i + 1:]
            break
    out = {}
    types, ntypes = set(), set()
    case = False
    for o in [x for x in opts.split(",") if x]:
        key, _, val = o.partition("=")
        bare = key.lstrip("~")
        if key in PARTY:
            out["p"] = PARTY[key]
        elif bare in TYPES:
            (ntypes if key.startswith("~") else types).add(TYPES[bare])
        elif key in ("domain", "from"):
            yes, no = split_domains(val, "|")
            if yes:
                out["d"] = "|".join(yes)
            if no:
                out["nd"] = "|".join(no)
        elif key == "to":
            yes, no = split_domains(val, "|")
            if yes:
                out["t"] = "|".join(yes)
            if no:
                out["nt"] = "|".join(no)
        elif key == "denyallow":
            out["nt"] = "|".join(split_domains(val, "|")[0])
        elif key == "important":
            action = "i" if action == "b" else action
        elif key in ("popup", "popunder"):
            out["pop"] = "1"
        elif key in ("document", "doc"):
            out["doc"] = "1"
        elif key == "all":
            out["pop"] = "1"
            out["all"] = "1"
        elif key in ("generichide", "ghide", "elemhide", "ehide"):
            out["gh"] = "1"
        elif key in ("redirect",):
            pass
        elif key == "match-case":
            case = True
        elif key in ("reason", "badfilter"):
            pass
        elif bare in SKIP:
            return None
        else:
            return None
    if case:
        out["mc"] = "1"
    if types:
        out["ty"] = "|".join(sorted(types))
    elif ntypes:
        out["ty"] = "|".join(sorted(set(TYPES.values()) - ntypes))
    if action == "e" and "gh" in out and "ty" not in out and "doc" not in out:
        pass
    elif "gh" in out and action != "e":
        return None
    if not case:
        pattern = pattern.lower() if not (pattern.startswith("/") and pattern.endswith("/")) else pattern
    if pattern in ("", "*", "|", "||") and not out.get("d") and not out.get("t"):
        return None
    if pattern.startswith("/") and pattern.endswith("/") and len(pattern) > 2:
        try:
            re.compile(pattern[1:-1])
        except re.error:
            return None
        out["re"] = "1"
    return cat, action, pattern, ";".join(f"{k}={v}" for k, v in sorted(out.items()))


def cosmetic(line):
    m = re.match(r"^([^#]*)#(@?)#(.*)$", line)
    if not m or line.find("#$#") >= 0 or line.find("#?#") >= 0 or line.find("#%#") >= 0:
        return None
    domains, exc, body = m.group(1), m.group(2) == "@", m.group(3)
    yes, no = split_domains(domains, ",")
    if body.startswith("+js(") and body.endswith(")"):
        args = split_args(body[4:-1])
        if not args or not args[0]:
            return ("j", yes, no, exc, "")
        name = args[0].strip()
        if name.endswith(".js"):
            name = name[:-3]
        canon = ALIAS.get(name)
        if canon is None:
            return None
        return ("j", yes, no, exc, json.dumps([canon] + args[1:], ensure_ascii=False, separators=(",", ":")))
    if body.startswith("+js") or body.startswith("^") or body.startswith("+"):
        return None
    style = None
    sm = re.search(r":style\((.*)\)$", body)
    if sm:
        style = sm.group(1)
        body = body[:sm.start()]
    if PROCEDURAL.search(body) or not body.strip():
        return None
    return ("c", yes, no, exc, body.strip() + ("{" + style + "}" if style else ""))


def split_args(s):
    out, cur, i = [], [], 0
    while i < len(s):
        c = s[i]
        if c == "\\" and i + 1 < len(s) and s[i + 1] == ",":
            cur.append(",")
            i += 2
            continue
        if c == ",":
            out.append("".join(cur).strip())
            cur = []
        else:
            cur.append(c)
        i += 1
    out.append("".join(cur).strip())
    return [a[1:-1] if len(a) >= 2 and a[0] == a[-1] and a[0] in "'\"" else a for a in out]


def main(out, tools):
    net, bad, cos, js = [], set(), [], []
    sources = [(cat, url, None) for cat, url in LISTS] + [(cat, None, os.path.join(tools, name)) for cat, name in LOCAL]
    for cat, url, path in sources:
        text = open(path, encoding="utf-8").read() if path else fetch(url)
        base = url.rsplit("/", 1)[0] + "/" if url else None
        n = 0
        for line in lines(text, base):
            if re.search(r"#@?#|#@?\$#|#@?\?#|#@?%#", line) and not line.startswith("/"):
                c = cosmetic(line)
                if c:
                    (js if c[0] == "j" else cos).append(c)
                    n += 1
                continue
            if "$" in line and re.search(r"[$,]badfilter(\b|$)", line):
                bad.add(re.sub(r",?badfilter", "", line).rstrip("$"))
                continue
            r = network(line, cat)
            if r:
                net.append((r, line))
                n += 1
        print(url or path, n, file=sys.stderr)
    seen = set()
    with open(f"{out}/network.txt", "w", encoding="utf-8") as f:
        for r, line in net:
            if line in bad or r in seen:
                continue
            seen.add(r)
            f.write("\t".join(r) + "\n")
    with open(f"{out}/cosmetic.txt", "w", encoding="utf-8") as f:
        done = set()
        for kind, yes, no, exc, body in cos:
            row = ("x" if exc else ("s" if yes else "g")) + "\t" + ",".join(yes) + "\t" + ",".join(no) + "\t" + body
            if row not in done:
                done.add(row)
                f.write(row + "\n")
    with open(f"{out}/scriptlets.txt", "w", encoding="utf-8") as f:
        done = set()
        for kind, yes, no, exc, body in js:
            row = ("x" if exc else "s") + "\t" + ",".join(yes) + "\t" + ",".join(no) + "\t" + body
            if row not in done:
                done.add(row)
                f.write(row + "\n")
    print("network", len(seen), "cosmetic", len(cos), "scriptlets", len(js), file=sys.stderr)


if __name__ == "__main__":
    here = os.path.dirname(os.path.abspath(__file__))
    main(sys.argv[1] if len(sys.argv) > 1 else os.path.join(here, "..", "app/src/main/assets/block"), here)
