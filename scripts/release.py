"""Create a local signing identity, sign an APK or configure the production environment."""
import argparse
import base64
import getpass
import hashlib
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys
import tempfile

ROOT = Path(__file__).resolve().parent.parent
ALIAS = "zwielicht-rss"
REPO = "Licht-Kreis/Zwielicht-RSS"
DEFAULT_KEY = Path.home() / ".zwielicht" / "rss-release.p12"


def tool(name):
    paths = []
    for key in ("JAVA_HOME", "ANDROID_SDK_ROOT", "ANDROID_HOME", "LOCALAPPDATA"):
        if os.getenv(key):
            base = Path(os.environ[key])
            if key == "LOCALAPPDATA":
                base = base / "Android" / "Sdk"
            paths.append(str(base / ("bin" if key == "JAVA_HOME" else "build-tools/35.0.0")))
    result = shutil.which(name, path=os.pathsep.join(paths + [os.getenv("PATH", "")]))
    if not result:
        raise SystemExit(f"Could not find {name}. Check JDK 17 and Build Tools 35.0.0.")
    return result


def run(*args, env=None, data=b""):
    return subprocess.run(args, input=data, env=env, check=True, stdout=subprocess.PIPE).stdout


def main():
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("command", choices=["init", "fingerprint", "sign", "configure-github"])
    cli.add_argument("--key", type=Path, default=DEFAULT_KEY)
    cli.add_argument("--apk", type=Path, default=ROOT / "app/build/outputs/apk/release/app-release-unsigned.apk")
    args = cli.parse_args()
    key = args.key.expanduser().resolve()
    if ROOT in key.parents:
        cli.error("Keep the keystore outside the repository.")
    create = args.command == "init"
    if create and key.exists():
        cli.error("Keystore already exists. Use fingerprint to inspect it.")
    if not create and not key.is_file():
        cli.error("Missing signing key. Restore your original or use init for a new app.")
    if not sys.stdin.isatty():
        cli.error("Use an interactive terminal with hidden password entry.")
    password = getpass.getpass("Keystore password: ")
    if create:
        if len(password) < 16 or not re.fullmatch(r"[!-~]+", password):
            cli.error("Use at least 16 printable ASCII characters without spaces.")
        if getpass.getpass("Repeat password: ") != password:
            cli.error("Passwords differ.")
    env = dict(os.environ, ZW_SIGN_PASS=password)
    store = ["-alias", ALIAS, "-keystore", str(key), "-storepass:env", "ZW_SIGN_PASS"]
    if create:
        key.parent.mkdir(mode=0o700, parents=True, exist_ok=True)
        run(tool("keytool"), "-genkeypair", "-keyalg", "RSA", "-keysize", "4096",
            "-validity", "12000", "-storetype", "PKCS12", "-dname", "CN=Zwielicht RSS, O=Licht Kreis",
            *store, env=env)
        if os.name != "nt":
            key.chmod(0o600)
        print("Back up your keystore and password separately:", key)
    cert = run(tool("keytool"), "-exportcert", *store, env=env)
    digest = hashlib.sha256(cert).hexdigest()
    print("Certificate SHA-256", digest)
    if args.command == "configure-github":
        gh = tool("gh")
        print(f"Set four signing secrets and the public fingerprint in {REPO}, environment production.")
        if input("Type the repository name including owner to confirm: ").strip() != REPO:
            cli.error("Cancelled before uploading.")
        target = ["--repo", REPO, "--env", "production"]
        for name, value in [("RSS_KEYSTORE_BASE64", base64.b64encode(key.read_bytes())),
                            ("RSS_KEY_ALIAS", ALIAS.encode()), ("RSS_STORE_PASSWORD", password.encode()),
                            ("RSS_KEY_PASSWORD", password.encode())]:
            run(gh, "secret", "set", name, *target, data=value)
        run(gh, "variable", "set", "RSS_CERT_SHA256", *target, "--body", digest)
        print("Configured production.")
    elif args.command == "sign":
        source = args.apk.resolve(strict=True)
        version = re.search(r"versionName '([^']+)'", (ROOT / "app/build.gradle").read_text()).group(1)
        result = source.with_name(f"Zwielicht-RSS-{version}-arm64.apk")
        if result.exists():
            cli.error("Move the existing output before signing again.")
        info = run(tool("aapt"), "dump", "badging", str(source)).decode("utf8", "replace")
        if ("package: name='org.lichtkreis.rss'" not in info or "application-debuggable" in info or
                f"versionName='{version}'" not in info):
            cli.error("APK does not match this production release.")
        with tempfile.TemporaryDirectory(dir=result.parent) as tmp:
            signed = str(Path(tmp) / "signed.apk")
            run(tool("apksigner"), "sign", "--ks", str(key), "--ks-key-alias", ALIAS,
                "--ks-pass", "env:ZW_SIGN_PASS", "--key-pass", "env:ZW_SIGN_PASS",
                "--out", signed, str(source), env=env)
            report = run(tool("apksigner"), "verify", "--print-certs", signed)
            if b"Signer #1 certificate SHA-256 digest: " + digest.encode() not in report:
                cli.error("Unexpected signing identity.")
            run(tool("zipalign"), "-c", "-P", "16", "4", signed)
            Path(signed).rename(result)
        checksum = hashlib.sha256(result.read_bytes()).hexdigest()
        result.with_suffix(".apk.sha256").write_bytes(f"{checksum}  {result.name}\n".encode())
        print("Verified", result)


if __name__ == "__main__":
    main()
