"""Publish the exact MPP recorded in the reviewed Hiro release candidate."""
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
import tempfile
from zipfile import ZipFile
from verify_manager import verify

repo = os.environ["GITHUB_REPOSITORY"]
def gh(*arguments, capture=False):
    result = subprocess.run(["gh", *arguments], check=True, timeout=120, text=True, stdout=subprocess.PIPE if capture else None)
    return result.stdout if capture else None
def checksum(path):
    with path.open("rb") as handle:
        return hashlib.file_digest(handle, "sha256").hexdigest()
def require(condition, message):
    if not condition:
        raise ValueError(message)

def publish(final, tmp):
    """Resume only an unambiguous, matching draft. Never overwrite a completed asset."""
    import http.client
    import time

    title = "Hiro Morphe Patches " + version
    size = final.stat().st_size
    require(size == candidate.get("upload_bytes", size), "Wrong candidate size")
    path = f"repos/{repo}/releases"

    def api(endpoint, method="GET", payload=None):
        args = ["gh", "api", endpoint, "--method", method]
        if payload is not None:
            args += ["--input", "-"]
        result = subprocess.run(args, check=True, capture_output=True, timeout=50,
                                input=json.dumps(payload).encode() if payload is not None else None)
        return json.loads(result.stdout) if result.stdout else None

    def validate(release):
        require(release["tag_name"] == tag and release["name"] == title and
                not release["prerelease"], "Release identity differs")
        if release["draft"]:
            require(feed["version"] == base, "Cannot promote unfinished release")
            require((release["body"] or "").strip() == candidate["notes"].strip(),
                    "Draft notes differ")
            target = release["target_commitish"]
            require(re.fullmatch("[0-9a-f]{40}", target), "Unknown draft target")
            if target != os.environ["GITHUB_SHA"]:
                source = json.loads(gh("api", f"repos/{repo}/contents/releases/hiro-release.json?ref={target}",
                                       "-H", "Accept: application/vnd.github.raw+json", capture=True))
                for key in ("version", "sha256", "base", "base_sha256", "notes"):
                    require(source[key] == candidate[key], "Draft belongs to another candidate")
            require(all(a["name"] == name for a in release["assets"]), "Unexpected draft assets")
        assets = [a for a in release["assets"] if a["name"] == name]
        require(len(assets) <= 1, "Duplicate release assets")
        return assets[0] if assets else None

    def check_asset(a):
        require(a and a["name"] == name and a["state"] == "uploaded" and a["size"] == size,
                "Incomplete or different release asset")
        if a.get("digest"):
            require(a["digest"] == "sha256:" + candidate["sha256"], "Asset digest mismatch")

    def upload(rid):
        print(f"Uploading {name}, {size} bytes to draft {rid}", flush=True)
        conn = http.client.HTTPSConnection("uploads.github.com", timeout=55)
        try:
            conn.putrequest("POST", f"/{path}/{rid}/assets?name={name}")
            conn.putheader("User-Agent", "Hiro-release")
            conn.putheader("Authorization", "Bearer " + os.environ["GH_TOKEN"])
            conn.putheader("Content-Type", "application/octet-stream")
            conn.putheader("Content-Length", str(size))
            conn.endheaders()
            sent, start = 0, time.monotonic()
            with final.open("rb") as src:
                for block in iter(lambda: src.read(1024 * 1024), b""):
                    require(time.monotonic()-start < 195, "Upload timed out")
                    conn.send(block)
                    sent += len(block)
                    if sent % (64 * 1024 * 1024) == 0 or sent == size:
                        print("Sent", sent, "bytes", flush=True)
            response = conn.getresponse()
            require(response.status == 201, f"Upload failed with HTTP {response.status}")
            return json.load(response)
        finally:
            conn.close()

    require(feed["version"] in (base, version), "Unexpected update channel")
    print("Checking published releases and drafts for", tag, flush=True)
    matches = []
    page = 1
    while True:
        data = api(f"{path}?per_page=100&page={page}")
        require(isinstance(data, list), "Could not list releases")
        matches.extend(r for r in data if r["tag_name"] == tag or
                       (r["draft"] and r["name"] == title))
        if len(data) < 100:
            break
        page += 1
    require(len(matches) < 2, "Ambiguous existing releases")
    if matches:
        release = matches[0]
    else:
        require(feed["version"] == base, "Cannot create after promotion")
        release = api(path, "POST", {"tag_name": tag, "target_commitish": os.environ["GITHUB_SHA"],
                      "name": title, "body": candidate["notes"]+"\n", "draft": True, "prerelease": False})
        require(release["draft"], "Expected a draft")
    rid = int(release["id"])
    endpoint = f"{path}/{rid}"
    release = api(endpoint)
    a = validate(release)
    print("Release", rid, "draft", release["draft"], "asset", a and a["state"], flush=True)
    if release["draft"]:
        if a and a["state"] == "starter" and a["size"] == 0:
            # Only discard an empty upload placeholder from this interrupted draft.
            current = api(endpoint)
            stub = validate(current)
            require(current["draft"] and stub and stub["id"] == a["id"] and
                    stub["state"] == "starter" and stub["size"] == 0, "Draft changed")
            api(f"{path}/assets/{int(stub['id'])}", "DELETE")
            a = None
        if not a:
            a = upload(rid)
        check_asset(a)
        print("Verifying uploaded draft bytes", flush=True)
        downloaded = tmp/"draft.mpp"
        with downloaded.open("xb") as dest:
            subprocess.run(["gh", "api", f"{path}/assets/{int(a['id'])}", "-H",
                            "Accept: application/octet-stream"], check=True, stdout=dest, timeout=120)
        require(checksum(downloaded) == candidate["sha256"], "Draft asset differs")
        current = api(endpoint)
        seen = validate(current)
        check_asset(seen)
        require(current["draft"] and seen["id"] == a["id"], "Draft changed")
        release = api(endpoint, "PATCH", {"draft": False, "make_latest": "false"})
        require(not release["draft"], "Draft was not published")
        a = validate(release)
    check_asset(a)
    print("Verifying published bytes", flush=True)
    downloaded = tmp/"verified.mpp"
    gh("release", "download", tag, "--repo", repo, "-p", name, "-O", str(downloaded))
    require(checksum(downloaded) == candidate["sha256"], "Published release asset differs")
    print("Verified", name, size, candidate["sha256"], flush=True)
    if feed["version"] == version:
        require(feed["download_url"] == a["browser_download_url"], "Wrong Manager URL")
        gh("release", "edit", tag, "--repo", repo, "--latest")


candidate = json.loads(Path("releases/hiro-release.json").read_text())
version, base = candidate["version"], candidate["base"]
for key in (version, base):
    require(re.fullmatch(r"[0-9]+\.[0-9]+\.[0-9]+", key), "Invalid bundle version")
for key in ("sha256","base_sha256"):
    require(re.fullmatch(r"[0-9a-f]{64}", candidate[key]), "Invalid release checksum")
require(tuple(map(int,version.split("."))) > tuple(map(int,base.split("."))), "Bundle version must increase")
tag = "hiro-v" + version
name = f"Hiro_Morphe_Patches_v{version}.mpp"
asset = lambda v: f"Hiro_Morphe_Patches_v{v}.mpp"
feed = json.loads(Path("patches-bundle.json").read_text())
with tempfile.TemporaryDirectory() as work:
    tmp = Path(work)
    old, final = tmp/"base.mpp", tmp/name
    gh("release","download","hiro-v"+base,"--repo",repo,"-p",asset(base),"-O",str(old))
    require(checksum(old)==candidate["base_sha256"], "Previous release has different bytes")
    # Transport large deltas in ordered, individually verified chunks.
    # The original single-file format remains valid for all earlier releases.
    delta = Path("releases/hiro-bundles") / version / "delta.zst"
    if "delta_parts" in candidate:
        parts = candidate["delta_parts"]
        require(isinstance(parts, list) and 1 <= len(parts) <= 99 and not delta.exists(), "Invalid delta layout")
        folder = delta.parent
        delta = tmp / "delta.zst"
        with delta.open("xb") as output:
            for index, expected in enumerate(parts):
                part = folder / f"delta.zst.{index:02d}"
                require(part.is_file() and not part.is_symlink() and checksum(part) == expected,
                        f"Delta chunk {index} failed checksum")
                with part.open("rb") as source:
                    for block in iter(lambda: source.read(1024 * 1024), b""):
                        output.write(block)
        require(checksum(delta) == candidate["delta_sha256"], "Reassembled delta failed checksum")
    subprocess.run(["zstd","-q","-d","--long=26","--patch-from="+str(old),
                    str(delta),"-o",str(final)],check=True)
    require(checksum(final)==candidate["sha256"],"Reconstructed MPP differs from the verified build")
    with ZipFile(final) as archive:
        manifest = archive.read("META-INF/MANIFEST.MF").decode().splitlines()
        require("Version: "+version in manifest,"Wrong MPP manifest version")
    entry_path = Path("releases/hiro-bundles") / version / "manager-entry.md"
    entry = entry_path.read_text().strip()
    if feed["version"] == version:
        live_notes = Path("CHANGELOG.md").read_text()
        require(live_notes.startswith(entry + "\n"), "Promoted changelog differs from the reviewed entry")
    else:
        live_notes = entry + "\n\n" + Path("CHANGELOG.md").read_text()
    verify(final, base, version, live_notes)
    publish(final, tmp)
