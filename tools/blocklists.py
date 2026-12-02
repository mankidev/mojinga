import re
import sys
import urllib.request

LISTS = {
    "ads": "https://easylist.to/easylist/easylist.txt",
    "trackers": "https://easylist.to/easylist/easyprivacy.txt",
}
RULE = re.compile(r"^\|\|([a-z0-9.-]+\.[a-z]{2,})\^(\$(.*))?$")
SKIP_OPTIONS = {"domain", "first-party", "~third-party", "1p", "popup", "document", "csp", "redirect", "removeparam", "badfilter"}


def hosts(text):
    block, allow = set(), set()
    for line in text.splitlines():
        line = line.strip()
        exception = line.startswith("@@")
        m = RULE.match(line[2:] if exception else line)
        if not m:
            continue
        options = (m.group(3) or "").split(",")
        if any(o.split("=")[0] in SKIP_OPTIONS for o in options if o):
            continue
        (allow if exception else block).add(m.group(1))
    return sorted(block - allow)


def main(out):
    for name, url in LISTS.items():
        req = urllib.request.Request(url, headers={"User-Agent": "Mozilla/5.0"})
        text = urllib.request.urlopen(req, timeout=60).read().decode("utf-8", "replace")
        found = hosts(text)
        with open(f"{out}/{name}.txt", "w") as f:
            f.write("\n".join(found) + "\n")
        print(name, len(found))


if __name__ == "__main__":
    main(sys.argv[1] if len(sys.argv) > 1 else "app/src/main/assets/block")
