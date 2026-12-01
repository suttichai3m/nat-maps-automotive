"""Run on a trusted machine with Android SDK build-tools and the verifier credential."""
import argparse
import getpass
import hashlib
import json
import re
import subprocess
import tempfile
import urllib.request
from pathlib import Path

parser = argparse.ArgumentParser()
parser.add_argument("server")
parser.add_argument("draft_id")
parser.add_argument("--build-tools", type=Path, required=True)
args = parser.parse_args()
if not re.fullmatch(r"https://[a-z0-9.-]+\.workers\.dev", args.server):
    parser.error("Use the HTTPS NAT OTA Worker origin")
if not re.fullmatch(r"[a-f0-9-]{36}", args.draft_id):
    parser.error("Invalid draft ID")
token = getpass.getpass("Verifier credential: ")

class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, *unused):
        return None

def request(path, data=None):
    return urllib.request.build_opener(NoRedirect()).open(
        urllib.request.Request(args.server + path, data=data, headers={
            "Authorization": "Bearer " + token, "Content-Type": "application/json"
        }), timeout=90)

def tool(name, *parameters):
    return subprocess.check_output([args.build_tools / name, *parameters], text=True)

with tempfile.TemporaryDirectory() as tmp:
    apk = Path(tmp) / "draft.apk"
    digest = hashlib.sha256()
    size = 0
    with request("/download/" + args.draft_id) as response, apk.open("wb") as out:
        while chunk := response.read(65536):
            size += len(chunk)
            if size > 256 * 1024 * 1024:
                raise SystemExit("APK exceeds supported size")
            digest.update(chunk)
            out.write(chunk)
    signatures = tool("apksigner", "verify", "--print-certs", str(apk))
    signers = re.findall(r"^Signer #\d+ certificate SHA-256 digest: ([0-9a-f]+)$", signatures, re.M)
    manifest = tool("aapt", "dump", "badging", str(apk))
    package = re.search(r"^package: name='([^']+)' versionCode='(\d+)' versionName='([^']+)'",manifest,re.M)
    sdk = re.search(r"^sdkVersion:'(\d+)'",manifest,re.M)
    if len(signers)!=1 or not package or not sdk:
        raise SystemExit("APK requires one verified signer and a readable Android manifest")
    attestation = dict(package=package[1],version_code=int(package[2]),version=package[3],
                       min_sdk=int(sdk[1]),signer=signers[0],sha256=digest.hexdigest(),size=size)
    with request("/releases/" + args.draft_id + "/verify",json.dumps(attestation).encode()) as response:
        print(response.read().decode())
