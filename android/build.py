"""Build and sign the Neo Notes AI APK with the Android SDK tools only (no Gradle).

Usage: python android/build.py [output.apk]
Needs: ANDROID_HOME (or ANDROID_SDK_ROOT) with build-tools and a platform.
"""
import glob
import os
import shutil
import subprocess
import sys
import zipfile

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(HERE)
BUILD = os.path.join(HERE, "build")
WIN = os.name == "nt"


def sdk():
    for k in ("ANDROID_HOME", "ANDROID_SDK_ROOT"):
        p = os.environ.get(k)
        if p and os.path.isdir(p):
            return p
    for p in (
        os.path.expanduser("~/AppData/Local/Android/Sdk"),
        os.path.expanduser("~/Android/Sdk"),
        "/usr/local/lib/android/sdk",
    ):
        if os.path.isdir(p):
            return p
    sys.exit("Android SDK not found. Set ANDROID_HOME.")


def run(cmd):
    print(">", " ".join(str(c) for c in cmd))
    r = subprocess.run(cmd, shell=WIN and str(cmd[0]).lower().endswith(".bat"))
    if r.returncode != 0:
        sys.exit("Command failed with code %d" % r.returncode)


def tool(build_tools, name):
    if WIN:
        for ext in (".exe", ".bat", ".cmd"):
            p = os.path.join(build_tools, name + ext)
            if os.path.isfile(p):
                return p
    return os.path.join(build_tools, name)


def main():
    out = os.path.abspath(sys.argv[1]) if len(sys.argv) > 1 else os.path.join(ROOT, "neo-notes-ai.apk")
    s = sdk()
    bt_dir = os.path.join(s, "build-tools")
    bt = sorted(os.listdir(bt_dir))[-1]
    build_tools = os.path.join(bt_dir, bt)
    platforms = sorted(glob.glob(os.path.join(s, "platforms", "android-*")))
    if not platforms:
        sys.exit("No Android platform installed in SDK.")
    android_jar = os.path.join(platforms[-1], "android.jar")

    if os.path.isdir(BUILD):
        shutil.rmtree(BUILD)
    gen = os.path.join(BUILD, "gen")
    classes = os.path.join(BUILD, "classes")
    dex = os.path.join(BUILD, "dex")
    for d in (gen, classes, dex):
        os.makedirs(d)

    # 1. Compile resources
    res_zip = os.path.join(BUILD, "res.zip")
    run([tool(build_tools, "aapt2"), "compile", "--dir", os.path.join(HERE, "res"), "-o", res_zip])

    # 2. Link resources and manifest into the base APK
    base_apk = os.path.join(BUILD, "base.apk")
    run([
        tool(build_tools, "aapt2"), "link",
        "-I", android_jar,
        "--manifest", os.path.join(HERE, "AndroidManifest.xml"),
        "-o", base_apk,
        res_zip,
        "--java", gen,
        "--min-sdk-version", "24",
        "--target-sdk-version", "35",
        "--version-code", "8",
        "--version-name", "1.7",
        "--auto-add-overlay",
    ])

    # 3. Compile Java
    sources = glob.glob(os.path.join(HERE, "src", "**", "*.java"), recursive=True)
    sources += glob.glob(os.path.join(gen, "**", "*.java"), recursive=True)
    run(["javac", "-source", "8", "-target", "8", "-encoding", "UTF-8",
         "-classpath", android_jar, "-d", classes] + sources)

    # 4. Dex
    class_files = glob.glob(os.path.join(classes, "**", "*.class"), recursive=True)
    run([tool(build_tools, "d8"), "--release", "--lib", android_jar,
         "--min-api", "24", "--output", dex] + class_files)

    # 5. Add classes.dex to the APK
    with zipfile.ZipFile(base_apk, "a", zipfile.ZIP_DEFLATED) as z:
        z.write(os.path.join(dex, "classes.dex"), "classes.dex")

    # 6. Align
    aligned = os.path.join(BUILD, "aligned.apk")
    run([tool(build_tools, "zipalign"), "-f", "-p", "4", base_apk, aligned])

    # 7. Sign (release key kept in the repo so every build has the same signature)
    ks = os.path.join(HERE, "neo-notes.jks")
    if not os.path.isfile(ks):
        run(["keytool", "-genkeypair", "-keystore", ks, "-storetype", "PKCS12",
             "-alias", "neonotes", "-keyalg", "RSA", "-keysize", "2048",
             "-validity", "10000", "-storepass", "neonotes123", "-keypass", "neonotes123",
             "-dname", "CN=Neo Notes AI,O=Neo Notes,C=IN"])
    run([tool(build_tools, "apksigner"), "sign",
         "--ks", ks, "--ks-key-alias", "neonotes",
         "--ks-pass", "pass:neonotes123", "--key-pass", "pass:neonotes123",
         "--out", out, aligned])

    run([tool(build_tools, "apksigner"), "verify", "--print-certs", out])
    print("APK ready:", out, "(%.2f MB)" % (os.path.getsize(out) / 1048576.0))


if __name__ == "__main__":
    main()
