"""Run on a trusted machine with Android SDK build-tools and the verifier credential."""
import argparse
import getpass
import hashlib
import json
import os
import time
from urllib.error import HTTPError
import re
import subprocess
import tempfile
from contextlib import contextmanager
from pathlib import Path

parser = argparse.ArgumentParser()
parser.add_argument("server")
parser.add_argument("draft_id", nargs="?")
parser.add_argument("--watch", action="store_true")
parser.add_argument("--build-tools", type=Path, required=True)
args = parser.parse_args()
if not re.fullmatch(r"https://[a-z0-9.-]+\.workers\.dev", args.server):
    parser.error("Use the HTTPS NAT OTA Worker origin")
if not args.watch and not re.fullmatch(r"[a-f0-9-]{36}", args.draft_id or ""):
    parser.error("Invalid draft ID")
token = os.environ.get("NAT_OTA_VERIFIER_TOKEN") or getpass.getpass("Verifier credential: ")

@contextmanager
def request(path, data=None):
    # Pass credentials via stdin, where they cannot appear in a process listing.
    # No redirect is followed, so the token stays scoped to this origin.
    config = "url = " + json.dumps(args.server + path) + "\n"
    config += "header = " + json.dumps("Authorization: Bearer " + token) + "\n"
    if data is not None:
        config += 'header = "Content-Type: application/json"\n'
        config += "data = " + json.dumps(data.decode()) + "\n"
    with tempfile.TemporaryDirectory() as directory:
        target = Path(directory) / "response"
        result = subprocess.run(
            ["/usr/bin/curl", "--disable", "--silent", "--show-error", "--max-time", "300",
             "--max-filesize", str(256 * 1024 * 1024), "--output", str(target), "--write-out", "%{http_code}", "--config", "-"],
            input=config.encode(), capture_output=True,
        )
        if result.returncode:
            raise OSError("OTA transfer failed")
        status = int(result.stdout)
        if not 200 <= status < 300:
            raise HTTPError(args.server, status, "OTA request failed", None, None)
        with target.open("rb") as response:
            yield response

def tool(name, *parameters):
    return subprocess.check_output([args.build_tools / name, *parameters], text=True)

def verify(draft_id):
    with request("/releases/"+draft_id+"/claim",b"{}"):
        pass
    with tempfile.TemporaryDirectory() as tmp:
        apk = Path(tmp) / "draft.apk"
        digest = hashlib.sha256()
        size = 0
        with request("/download/" + draft_id) as response, apk.open("wb") as out:
            while chunk := response.read(65536):
                size += len(chunk)
                if size > 256 * 1024 * 1024:
                    raise ValueError("APK exceeds supported size")
                digest.update(chunk)
                out.write(chunk)
        signatures = tool("apksigner", "verify", "--print-certs", str(apk))
        signers = re.findall(r"^Signer #\d+ certificate SHA-256 digest: ([0-9a-f]+)$", signatures, re.M)
        manifest = tool("aapt", "dump", "badging", str(apk))
        package = re.search(r"^package: name='([^']+)' versionCode='(\d+)' versionName='([^']+)'",manifest,re.M)
        sdk = re.search(r"^sdkVersion:'(\d+)'",manifest,re.M)
        if len(signers)!=1 or not package or not sdk:
            raise ValueError("APK requires one verified signer and a readable Android manifest")
        attestation = dict(package=package[1],version_code=int(package[2]),version=package[3],
                           min_sdk=int(sdk[1]),signer=signers[0],sha256=digest.hexdigest(),size=size)
        with request("/releases/" + draft_id + "/verify",json.dumps(attestation).encode()) as response:
            print(response.read().decode())

def process(draft_id):
    try:
        verify(draft_id)
    except (ValueError, subprocess.CalledProcessError):
        with request("/releases/"+draft_id+"/reject",b"{}"):
            pass
        print("Rejected APK", draft_id)
    except HTTPError as error:
        if error.code not in (409, 422):
            raise
        if error.code == 422:
            with request("/releases/"+draft_id+"/reject",b"{}"):
                pass

if args.watch:
    while True:
        try:
            with request("/verification-queue") as response:
                drafts=json.load(response)["drafts"]
            for row in drafts:
                process(row["id"])
        except OSError as error:
            print("Queue unavailable:",type(error).__name__,flush=True)
        time.sleep(30)
else:
    process(args.draft_id)
