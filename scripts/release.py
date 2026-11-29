#!/usr/bin/env python3
"""Stage or verify signed GitHub Releases and maintainer-only build inputs."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import tempfile
import zipfile

ROOT = Path(__file__).resolve().parents[1]
REPO = "jueming0731/douyin-tv-jueming"
PACKAGE = "org.tv.douyin.carplay"
CERT = "73bde0fbf0140b945d52ec33607897c6d977b38aef43cb4dda17153a85b86124"
APK = "douyin-tv.apk"
MANIFEST = "update.json"
BUILD_INPUTS = "build-inputs-tv6.7"


def output(*args):
    return subprocess.check_output(args, cwd=ROOT, text=True).strip()


def gh(*args):
    return output("gh", *args, "--repo", REPO)


def version(commit=None):
    path = "patches/prepared/changes.patch"
    patch = output("git", "show", f"{commit}:{path}") if commit else (ROOT / path).read_text()
    apktool = patch.split("+++ b/apktool.yml\n", 1)[1].split("\n--- a/", 1)[0]
    code = int(re.search(r"(?m)^\+  versionCode: ([0-9]+)$", apktool)[1])
    name = re.search(r"(?m)^\+  versionName: ((?:9\.9\.2002-tv\.)?([0-9]+\.[0-9]+\.[0-9]+))$", apktool)
    return code, name[1], "v" + name[2]


def sha256(stream):
    digest = hashlib.sha256()
    for block in iter(lambda: stream.read(1024 * 1024), b""):
        digest.update(block)
    return digest.hexdigest()


def package_metadata(apk, tools, declared_version):
    line = output(str(tools / "aapt"), "dump", "badging", str(apk)).splitlines()[0]
    code, name, _ = declared_version
    expected = f"package: name='{PACKAGE}' versionCode='{code}' versionName='{name}'"
    if not (line == expected or line.startswith(expected + " ")):
        raise ValueError(f"Unexpected APK identity: {line}")


def payload(apk):
    """Compare uncompressed entry hashes. APK signing may add META-INF v1 records."""
    with zipfile.ZipFile(apk) as archive:
        result = {}
        for entry in archive.infolist():
            if entry.is_dir() or re.fullmatch(
                r"META-INF/(MANIFEST\.MF|[^/]+\.(SF|RSA|DSA|EC))", entry.filename
            ):
                continue
            if entry.filename in result:
                raise ValueError(f"Duplicate APK entry: {entry.filename}")
            with archive.open(entry) as stream:
                result[entry.filename] = sha256(stream)
        return result


def build_run(run_id, attempt=None):
    if type(run_id) is not int or run_id <= 0 or (attempt is not None and (type(attempt) is not int or attempt <= 0)):
        raise ValueError("Invalid build run ID or attempt")
    selection = ("--attempt", str(attempt)) if attempt is not None else ()
    run = json.loads(gh("run", "view", str(run_id), *selection, "--json",
                        "workflowName,headBranch,headSha,conclusion,event,attempt"))
    if (run["workflowName"], run["headBranch"], run["conclusion"], run["event"]) != (
            "Android build", "main", "success", "workflow_dispatch"):
        raise ValueError("Choose a successful manually staged Android build on main")
    return run["headSha"], run["attempt"]


def require_build_draft(repo=REPO):
    release = json.loads(output("gh", "release", "view", BUILD_INPUTS, "--repo", repo, "--json", "isDraft"))
    if not release["isDraft"]:
        raise ValueError(f"Keep {BUILD_INPUTS} as a maintainer-only draft")


def build_asset(run_id, attempt):
    return f"douyin-tv-unsigned-{run_id}-{attempt}.apk"


def upload_build(args):
    require_build_draft()
    with tempfile.TemporaryDirectory() as tmp:
        apk = Path(tmp) / build_asset(args.run_id, args.attempt)
        shutil.copyfile(args.apk, apk)
        gh("release", "upload", BUILD_INPUTS, str(apk))


def verify_apk(apk, unsigned, tools, run_id, attempt, commit):
    declared_version = version(commit)
    package_metadata(apk, tools, declared_version)
    package_metadata(unsigned, tools, declared_version)
    certs = re.findall(
        r"(?m)^Signer #[0-9]+ certificate SHA-256 digest: ([a-f0-9]+)$",
        output(str(tools / "apksigner"), "verify", "--verbose", "--print-certs", str(apk)),
    )
    if certs != [CERT]:
        raise ValueError("Signed APK does not use the existing distribution certificate")
    with zipfile.ZipFile(apk) as archive:
        libraries = [name for name in archive.namelist() if name.startswith("lib/") and name.endswith(".so")]
    if len(libraries) != 62 or any(not name.startswith("lib/armeabi-v7a/") for name in libraries):
        raise ValueError("Expected 62 ARM32 libraries")
    if payload(apk) != payload(unsigned):
        raise ValueError("APK ABI or payload differs from the expected main build")
    code, name, tag = declared_version
    with apk.open("rb") as stream:
        digest = sha256(stream)
    return {
        "schema": 1, "packageName": PACKAGE, "versionCode": code, "versionName": name,
        "tag": tag, "apk": APK, "size": apk.stat().st_size, "sha256": digest,
        "sourceCommit": commit, "buildRunId": run_id, "buildRunAttempt": attempt,
    }


def download_build(run_id, attempt, folder):
    require_build_draft()
    asset = build_asset(run_id, attempt)
    gh("release", "download", BUILD_INPUTS, "--pattern", asset, "--dir", str(folder))
    return folder / asset


def verify_release(args):
    tag = args.tag
    if not re.fullmatch(r"v[0-9]+\.[0-9]+\.[0-9]+", tag):
        raise ValueError(f"Invalid release tag: {tag}")
    release = json.loads(gh("release", "view", tag, "--json", "isDraft,assets,body"))
    commit = output("git", "rev-parse", "--verify", f"refs/tags/{tag}^{{commit}}")
    subprocess.run(["git", "merge-base", "--is-ancestor", commit, "HEAD"], cwd=ROOT, check=True)
    code, _, expected_tag = version(commit)
    if expected_tag != tag:
        raise ValueError(f"Draft source declares {expected_tag}, received {tag}")
    disclaimer = output("git", "show", f"{commit}:docs/免责声明.md").replace("# ", "## ", 1)
    if disclaimer not in release["body"].replace("\r\n", "\n"):
        raise ValueError("Draft release notes must include the current disclaimer")
    if not release["isDraft"] or {item["name"] for item in release["assets"]} != {APK, MANIFEST}:
        raise ValueError("Expected an unpublished draft containing exactly the APK and update.json")
    with tempfile.TemporaryDirectory() as tmp:
        folder = Path(tmp)
        gh("release", "download", tag, "--pattern", APK, "--pattern", MANIFEST, "--dir", str(folder))
        metadata = json.loads((folder / MANIFEST).read_text())
        run_id, attempt = metadata["buildRunId"], metadata["buildRunAttempt"]
        if build_run(run_id, attempt) != (commit, attempt):
            raise ValueError("Release draft does not point to the verified main build attempt")
        unsigned = download_build(run_id, attempt, folder)
        expected = verify_apk(folder / APK, unsigned, args.tools, run_id, attempt, commit)
        if metadata != expected:
            raise ValueError("Release metadata does not match the verified APK")
        stable = json.loads(gh("release", "list", "--exclude-drafts", "--exclude-pre-releases",
                               "--json", "tagName,isLatest"))
        latest = next((item["tagName"] for item in stable if item["isLatest"]), None)
        if latest is not None:
            previous = json.loads(gh("release", "download", latest, "--pattern", MANIFEST, "--output", "-"))
            if code <= previous["versionCode"]:
                raise ValueError(f"Android versionCode must exceed the current official release {latest}")
    if args.github_output:
        with args.github_output.open("a") as github_output:
            github_output.write(f"staged_apk={build_asset(run_id, attempt)}\n")
    print(f"Verified {tag}, Android versionCode {code}, main commit {commit}")


def push_release_tag(commit, tag):
    remote = output("git", "remote", "get-url", "--push", "origin")
    if not re.fullmatch(r"(git@github\.com:|ssh://git@github\.com/|https://github\.com/)"
                        + re.escape(REPO) + r"(\.git)?", remote):
        raise ValueError("origin must push to the distribution repository")
    # A non-forced push reuses the same tag and rejects any retargeting.
    subprocess.run(["git", "push", "origin", f"{commit}:refs/tags/{tag}"], cwd=ROOT, check=True)


def stage(args):
    local = json.loads((ROOT / ".local/toolchain.json").read_text())
    tools = Path(local["ANDROID_SDK_ROOT"]) / "build-tools/34.0.0"
    os.environ["JAVA_HOME"] = local["JAVA_HOME"]
    commit, attempt = build_run(args.run_id)
    if commit != output("git", "rev-parse", "HEAD"):
        raise ValueError("Run staging from a checkout of the selected main build commit")
    declared_version = version(commit)
    tag = declared_version[2]
    args.output = args.output.resolve()
    if args.output.exists():
        raise FileExistsError(f"Choose a new output directory: {args.output}")
    notes_body = args.notes.read_text().rstrip()
    with tempfile.TemporaryDirectory() as tmp:
        folder = Path(tmp)
        unsigned = download_build(args.run_id, attempt, folder)
        package_metadata(unsigned, tools, declared_version)
        apk = folder / APK
        env = os.environ.copy()
        env.setdefault("TV_STORE_PASSWORD", "android")
        env.setdefault("TV_KEY_PASSWORD", "android")
        subprocess.run([
            str(tools / "apksigner"), "sign", "--ks",
            env.get("TV_KEYSTORE", local["TV_KEYSTORE"]),
            "--ks-pass", "env:TV_STORE_PASSWORD", "--key-pass", "env:TV_KEY_PASSWORD",
            "--out", str(apk), str(unsigned),
        ], env=env, check=True)
        metadata = verify_apk(apk, unsigned, tools, args.run_id, attempt, commit)
        args.output.mkdir(parents=True)
        apk = Path(shutil.copyfile(apk, args.output / APK))
    manifest = args.output / MANIFEST
    manifest.write_text(json.dumps(metadata, indent=2) + "\n")
    push_release_tag(commit, tag)
    with tempfile.TemporaryDirectory() as tmp:
        notes = Path(tmp) / "notes.md"
        disclaimer = (ROOT / "docs/免责声明.md").read_text()
        notes.write_text(notes_body + "\n\n" + disclaimer.replace("# ", "## ", 1))
        gh("release", "create", tag, str(apk), str(manifest), "--draft", "--verify-tag",
           "--title", f"抖音电视版 {tag}", "--notes-file", str(notes))
    print(f"Signed APK and manifest staged in Release draft {tag}: {args.output}")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    commands = parser.add_subparsers(dest="command", required=True)
    commands.add_parser("tag")
    verify = commands.add_parser("verify-build")
    verify.add_argument("apk", type=Path)
    verify.add_argument("--tools", required=True, type=Path)
    draft = commands.add_parser("verify-release")
    draft.add_argument("tag")
    draft.add_argument("--tools", required=True, type=Path)
    draft.add_argument("--github-output", type=Path)
    upload = commands.add_parser("upload-build")
    upload.add_argument("run_id", type=int)
    upload.add_argument("attempt", type=int)
    upload.add_argument("apk", type=Path)
    sign = commands.add_parser("stage")
    sign.add_argument("run_id", type=int)
    sign.add_argument("--notes", required=True, type=Path)
    sign.add_argument("--output", required=True, type=Path)
    args = parser.parse_args()
    try:
        if args.command == "tag":
            print(version()[2])
        elif args.command == "verify-build":
            package_metadata(args.apk.resolve(), args.tools, version())
        elif args.command == "verify-release":
            verify_release(args)
        elif args.command == "upload-build":
            upload_build(args)
        else:
            stage(args)
    except (OSError, ValueError, KeyError, AttributeError, subprocess.CalledProcessError) as error:
        parser.exit(1, f"{error}\n")


if __name__ == "__main__":
    main()
