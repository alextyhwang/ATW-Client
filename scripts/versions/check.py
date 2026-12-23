"""Ask every server whether it still gives out what a package wants from it.

python scripts/versions/check.py PACKAGE

Downloads nothing. Lunar replaces its files every few days and keeps the old ones for a while, but nobody says how long. Once one of
them is gone, new installs of a version fail in every package that names it, and people need a package with new pins.
Run this before a release and now and then after it.
"""
import collections
import concurrent.futures as cf
import http.client
import json
import sys
import threading
import urllib.parse
from pathlib import Path


def main():
    listed = json.loads((Path(sys.argv[1]) / "versions/files.json").read_text("utf-8"))
    catalog = json.loads((Path(sys.argv[1]) / "versions/catalog.json").read_text("utf-8"))
    wanted = {row[3] or listed["server"] + row[1]: row[2] for row in listed["files"] if row[3] or listed["server"]}
    wanted.update({mod["url"]: mod["size"] for version in catalog["versions"] for mod in version["speed"]})
    own = threading.local()

    def ask(item):
        url, size = item
        parts = urllib.parse.urlsplit(url)
        open_ones = own.__dict__.setdefault("open", {})
        for last in (False, False, True):
            try:
                if parts.netloc not in open_ones:
                    kind = http.client.HTTPSConnection if parts.scheme == "https" else http.client.HTTPConnection
                    open_ones[parts.netloc] = kind(parts.netloc, timeout=15)
                open_ones[parts.netloc].request("HEAD", parts.path, headers={"User-Agent": "Mozilla/5.0"})
                answer = open_ones[parts.netloc].getresponse()
                answer.read()
                if answer.status >= 500 and not last:
                    continue
                length = answer.getheader("Content-Length")
                return url, "gone" if answer.status == 404 else f"error {answer.status}" if answer.status != 200 else "another size" if length and int(length) != size else ""
            except (OSError, http.client.HTTPException):
                open_ones.pop(parts.netloc, None)
        return url, "no answer"

    with cf.ThreadPoolExecutor(40) as pool:
        bad = [(url, why) for url, why in pool.map(ask, wanted.items()) if why]
    for url, why in bad[:40]:
        print(why + ": " + url)
    servers = collections.Counter(urllib.parse.urlsplit(url).netloc for url in wanted)
    print(f"{len(wanted)} files asked for, {len(bad)} with a problem. " + ", ".join(f"{name} {count}" for name, count in servers.most_common()))
    return 1 if bad else 0


if __name__ == "__main__":
    sys.exit(main())
