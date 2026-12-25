#!/usr/bin/env python3
"""Google Play Android Publisher v3 via temporary OAuth access tokens."""
import argparse
import json
import os
import pathlib
import sys
import urllib.error
import urllib.parse
import urllib.request

PACKAGE = "net.manciotech.scorreggine"
BASE = f"https://androidpublisher.googleapis.com/androidpublisher/v3/applications/{PACKAGE}/edits"
UPLOAD = f"https://androidpublisher.googleapis.com/upload/androidpublisher/v3/applications/{PACKAGE}/edits"

def request(method, url, data=None, binary=False):
    payload = data if binary else (json.dumps(data).encode() if data is not None else None)
    headers = {"Authorization": "Bearer " + os.environ["PLAY_ACCESS_TOKEN"]}
    if payload is not None:
        headers["Content-Type"] = "application/octet-stream" if binary else "application/json"
    req = urllib.request.Request(url, data=payload, headers=headers, method=method)
    try:
        with urllib.request.urlopen(req, timeout=600 if binary else 60) as response:
            result = response.read()
            return json.loads(result) if result else {}
    except urllib.error.HTTPError as error:
        # Never log authorization headers or credentials.
        raise RuntimeError(f"Play API {method}: HTTP {error.code}: {error.read().decode(errors='replace')[:2000]}") from None

def open_edit():
    return request("POST", BASE, {})["id"]

def max_code(url, floor):
    bundles = request("GET", url + "/bundles").get("bundles", [])
    apks = request("GET", url + "/apks").get("apks", [])
    tracks = request("GET", url + "/tracks").get("tracks", [])
    codes = [int(x["versionCode"]) for x in bundles + apks]
    codes += [int(v) for t in tracks for r in t.get("releases", []) for v in r.get("versionCodes", [])]
    return max([floor] + codes)

def discard(url):
    try:
        request("DELETE", url)
    except Exception as error:
        print(f"Warning: could not discard edit: {error}", file=sys.stderr)

def next_code(floor):
    url = BASE + "/" + open_edit()
    try:
        code = max_code(url, floor) + 1
        if not 1 <= code <= 2100000000:
            raise ValueError("versionCode is outside Google Play limits")
        print(code)
    finally:
        discard(url)

def publish(args):
    edit = open_edit()
    url = BASE + "/" + edit
    committed = False
    try:
        highest = max_code(url, args.floor)
        if args.code <= highest:
            raise ValueError(f"versionCode {args.code} is no longer available (max observed {highest}); rerun the workflow.")
        track = urllib.parse.quote(args.track, safe="")
        track_url = url + "/tracks/" + track
        existing = request("GET", track_url)
        # A draft app can only hold drafts: the next one replaces the previous.
        blocking = ("inProgress", "halted") if args.status == "draft" else ("draft", "inProgress", "halted")
        if any(r.get("status") in blocking for r in existing.get("releases", [])):
            raise ValueError("Target track has a draft or staged rollout. Resolve it in Play Console before deploying.")
        uploaded = request("POST", f"{UPLOAD}/{edit}/bundles?uploadType=media", pathlib.Path(args.bundle).read_bytes(), binary=True)
        if int(uploaded["versionCode"]) != args.code:
            raise ValueError("Uploaded bundle versionCode does not match the requested release")
        request("PUT", track_url, {
            "track": args.track,
            "releases": [{"name": args.tag, "versionCodes": [str(args.code)], "status": args.status}],
        })
        request("POST", url + ":validate")
        result = request("POST", url + ":commit")
        committed = True
        print(f"Submitted {args.tag} (versionCode {args.code}) to {args.track}; edit {result.get('id', edit)}")
    finally:
        if not committed:
            discard(url)

def main():
    parser = argparse.ArgumentParser()
    sub = parser.add_subparsers(dest="command", required=True)
    next_parser = sub.add_parser("next-code")
    next_parser.add_argument("--floor", type=int, default=0)
    pub = sub.add_parser("publish")
    pub.add_argument("--floor", type=int, default=0)
    pub.add_argument("--track", required=True)
    pub.add_argument("--status", choices=("completed", "draft"), default="completed")
    pub.add_argument("--tag", required=True)
    pub.add_argument("--code", required=True, type=int)
    pub.add_argument("--bundle", required=True)
    args = parser.parse_args()
    if args.command == "next-code":
        next_code(args.floor)
    else:
        publish(args)

if __name__ == "__main__":
    main()
