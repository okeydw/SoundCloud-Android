import argparse
import hashlib
import io
import json
import os
import platform
import subprocess
import tempfile
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
VENDOR = ROOT / "vendor/discord-social-sdk"
OUTPUT = ROOT / "distribution/SoundCloud-Discord.zip"
INDEX = ROOT / "app/src/main/assets/discord-presence.json"
SOURCE = ROOT / "app/src/discord"
TARGETS = {"arm64-v8a": "aarch64-linux-android", "armeabi-v7a": "armv7a-linux-androideabi",
           "x86": "i686-linux-android", "x86_64": "x86_64-linux-android"}


def pack(entries):
    buffer = io.BytesIO()
    with zipfile.ZipFile(buffer, "w", compression=zipfile.ZIP_DEFLATED, compresslevel=9) as archive:
        for name, data in entries.items():
            entry = zipfile.ZipInfo(name, (2020, 1, 1, 0, 0, 0))
            entry.create_system = 3
            entry.external_attr = 0o100444 << 16
            archive.writestr(entry, data, compress_type=zipfile.ZIP_DEFLATED, compresslevel=9)
    return buffer.getvalue()


def fingerprint(data):
    return {"size": len(data), "sha256": hashlib.sha256(data).hexdigest()}


def build(args, work):
    sdk = args.android_sdk
    jdk = args.jdk
    ext = ".exe" if os.name == "nt" else ""
    host = {"Windows": "windows-x86_64", "Linux": "linux-x86_64", "Darwin": "darwin-x86_64"}[platform.system()]
    clang = sdk / "ndk/30.0.15729638/toolchains/llvm/prebuilt" / host / "bin" / ("clang++" + ext)
    android = sdk / "platforms/android-35/android.jar"
    manifest = {"abis": {}}
    parts = {}
    interface = "com/scd/android/PresenceEngine"
    bridge = "com/scd/android/DiscordRpc"
    args.output.parent.mkdir(parents=True, exist_ok=True)
    with zipfile.ZipFile(args.aar) as aar:
        jars = []
        for member in aar.namelist():
            if member == "classes.jar" or (member.startswith("libs/") and member.endswith(".jar")):
                jar = work / Path(member).name
                jar.write_bytes(aar.read(member))
                jars.append(jar)
        classes = work / "classes"
        classes.mkdir()
        javac = jdk / "bin" / ("javac" + ext)
        interface_src = ROOT / "core/src/main/java" / (interface + ".java")
        subprocess.run([javac, "--release", "8", "-classpath", os.pathsep.join(map(str,[android,*jars])),
                        "-d", classes, interface_src,
                        SOURCE / "module" / (bridge + ".java")], check=True)
        api_jar = work / "interface.jar"
        api_jar.write_bytes(pack({interface + ".class": (classes/(interface + ".class")).read_bytes()}))
        subprocess.run([jdk/"bin"/("java" + ext), "-cp", sdk/"build-tools/35.0.0/lib/d8.jar",
                        "com.android.tools.r8.D8", "--release", "--min-api", "26", "--lib", android,
                        "--classpath", api_jar, "--output", work, classes/(bridge + ".class"), *jars], check=True)
        if (work / "classes2.dex").exists():
            raise ValueError("Unexpected multidex module")
        dex = pack({"classes.dex": (work / "classes.dex").read_bytes()})
        for name in ("discordpp.h", "cdiscord.h"):
            (work / name).write_bytes(aar.read("prefab/modules/discord_partner_sdk/include/" + name))
        notice = args.notices.read_bytes()
        for abi, triple in TARGETS.items():
            lib = work / "libdiscord_partner_sdk.so"
            lib.write_bytes(aar.read("jni/" + abi + "/" + lib.name))
            native = work / "libscd_presence.so"
            subprocess.run([clang, "--target=" + triple + "26", "-std=c++17", "-Oz", "-DNDEBUG", "-fPIC", "-shared",
                            "-static-libstdc++", "-fvisibility=hidden", "-fvisibility-inlines-hidden",
                            "-ffunction-sections", "-fdata-sections", "-Wl,--gc-sections,--exclude-libs,ALL",
                            "-Wl,-z,max-page-size=16384,-soname,libscd_presence.so,--build-id=none,-s",
                            "-I", work, SOURCE/"cpp/DiscordRpc.cpp", "-L", work, "-ldiscord_partner_sdk",
                            "-o", native], check=True)
            payload = {"presence.jar": dex, lib.name: lib.read_bytes(), native.name: native.read_bytes(),
                       "NOTICE.txt": notice}
            data = pack(payload)
            info = fingerprint(data)
            name = f"{abi}.zip"
            parts[name] = data
            manifest["abis"][abi] = {**info, "files": {k: fingerprint(v) for k,v in payload.items()}}
    temporary = args.output.with_suffix(".zip.tmp")
    with zipfile.ZipFile(temporary, "w", compression=zipfile.ZIP_STORED) as bundle:
        for name, data in parts.items():
            entry = zipfile.ZipInfo(name, (2020, 1, 1, 0, 0, 0))
            entry.create_system = 3
            entry.external_attr = 0o100444 << 16
            bundle.writestr(entry, data)
            manifest["abis"][Path(name).stem]["offset"] = bundle.fp.tell() - len(data)
    temporary.replace(args.output)
    manifest.update(fingerprint(args.output.read_bytes()))
    print(f"{args.output.name}  {manifest['size']:,} bytes")
    INDEX.parent.mkdir(parents=True, exist_ok=True)
    INDEX.write_text(json.dumps(manifest, indent=2) + "\n", encoding="utf-8", newline="\n")


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--aar", type=Path, default=VENDOR/"discord_partner_sdk.aar")
    parser.add_argument("--notices", type=Path, default=VENDOR/"License-Notices.txt")
    parser.add_argument("--android-sdk", type=Path, default=os.getenv("ANDROID_HOME") or os.getenv("ANDROID_SDK_ROOT"))
    parser.add_argument("--jdk", type=Path, default=os.getenv("JAVA_HOME"))
    parser.add_argument("--output", type=Path, default=OUTPUT)
    args = parser.parse_args()
    if not args.android_sdk or not args.jdk:
        parser.error("Set ANDROID_HOME and JAVA_HOME or pass --android-sdk and --jdk")
    with tempfile.TemporaryDirectory() as tmp:
        build(args, Path(tmp))
