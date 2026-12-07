import os, re, sys, json, shutil, subprocess, zipfile, pathlib, glob
import xml.etree.ElementTree as ET

src_in = os.environ["APK_SRC"]
prompt = os.environ.get("PROMPT", "").strip() or "Analyze this app and describe how it works."
W = pathlib.Path("work"); O = pathlib.Path("out/project")
W.mkdir(exist_ok=True); O.mkdir(parents=True, exist_ok=True)

def run(cmd, **kw):
    print("+", " ".join(map(str, cmd)), flush=True)
    return subprocess.run(cmd, **kw)

# 1. fetch input
inp = W / "input.bin"
if src_in.startswith(("http://", "https://")):
    run(["curl", "-fL", "--retry", "3", "-o", str(inp), src_in], check=True)
else:
    shutil.copy(src_in, inp)
display = os.path.basename(src_in.split("?")[0]) or "app"

# 2. APK or XAPK
base = W / "base.apk"
splits = []
with zipfile.ZipFile(inp) as z:
    if "AndroidManifest.xml" in z.namelist():
        shutil.copy(inp, base)
    else:
        xd = W / "xapk"; xd.mkdir(exist_ok=True)
        best = None
        for n in z.namelist():
            if n.lower().endswith(".apk"):
                p = xd / pathlib.Path(n).name
                with z.open(n) as s, open(p, "wb") as d: shutil.copyfileobj(s, d)
                splits.append(p)
                with zipfile.ZipFile(p) as pz:
                    if "classes.dex" in pz.namelist() and (best is None or p.stat().st_size > best.stat().st_size):
                        best = p
            if n == "manifest.json":
                (O / "xapk_manifest.json").write_bytes(z.read(n))
        if not splits: sys.exit("No APK found inside the file")
        best = best or max(splits, key=lambda p: p.stat().st_size)
        shutil.copy(best, base)

# 3. tools
run(["curl", "-fL", "-o", "apktool.jar", "https://github.com/iBotPeaches/Apktool/releases/download/v2.9.3/apktool_2.9.3.jar"], check=True)
run(["curl", "-fL", "-o", "jadx.zip", "https://github.com/skylot/jadx/releases/download/v1.5.0/jadx-1.5.0.zip"], check=True)
run(["unzip", "-q", "-o", "jadx.zip", "-d", "jadx"], check=True)

# 4. apktool + jadx
run(["java", "-jar", "apktool.jar", "d", str(base), "-f", "-o", str(O / "apktool_out")], check=False)
run(["jadx/bin/jadx", "-d", str(O / "decompiled"), "--deobf", str(base)], check=False)

# 5. manifest facts
pkg, launcher, perms, comps = "?", "?", [], []
mf = O / "apktool_out" / "AndroidManifest.xml"
A = "{http://schemas.android.com/apk/res/android}"
if mf.exists():
    root = ET.parse(mf).getroot()
    pkg = root.get("package", "?")
    perms = [e.get(A + "name") for e in root.iter("uses-permission") if e.get(A + "name")]
    for kind in ("activity", "activity-alias", "service", "receiver", "provider"):
        for e in root.iter(kind):
            n = e.get(A + "name") or ""
            n = pkg + n if n.startswith(".") else (n if "." in n else pkg + "." + n)
            comps.append((kind, n))
            for f in e.iter("intent-filter"):
                acts = [x.get(A + "name") for x in f.iter("action")]
                cats = [x.get(A + "name") for x in f.iter("category")]
                if "android.intent.action.MAIN" in acts and "android.intent.category.LAUNCHER" in cats and launcher == "?":
                    launcher = n

# 6. REA (real engine)
rea_dir = O / "rea"; rea_dir.mkdir(exist_ok=True)
rea = os.environ.get("REA_BIN", "rea")
def rea_call(name, args):
    out = rea_dir / name
    with open(out, "w") as f:
        r = run([rea] + args + ["--json"], stdout=f, stderr=subprocess.PIPE, text=True, timeout=1500)
    if r.returncode != 0:
        (rea_dir / (name + ".error.txt")).write_text(r.stderr or "failed")
    return r.returncode == 0
ok_pkg = rea_call("inspect_android_package.json", ["inspect-android-package", str(base)])
if pkg != "?":
    rea_call("search_android_classes.json", ["search-android-classes", str(base), pkg, "--limit", "2000"])
if launcher != "?":
    rea_call("launcher_class.json", ["inspect-android-class", str(base), launcher])
    rea_call("launcher_onCreate.json", ["inspect-android-method", str(base), launcher, "onCreate"])
    rea_call("launcher_references.json", ["trace-android-references", str(base), launcher])

# 7. URLs from decompiled code
urls = {}
noise = ("schemas.android.com", "www.w3.org", "apache.org", "xmlpull.org", "example.com", "localhost")
pat = re.compile(r"https?://[^\s\"'<>\\)]+")
for p in glob.glob(str(O / "decompiled" / "sources" / "**" / "*.java"), recursive=True):
    try: t = open(p, encoding="utf-8", errors="ignore").read()
    except OSError: continue
    for u in pat.findall(t):
        u = u.rstrip(".,;")
        if len(u) > 12 and not any(n in u for n in noise): urls.setdefault(u, os.path.relpath(p, O / "decompiled"))
    if len(urls) > 1500: break
(O / "urls.txt").write_text("\n".join(f"{u}\t{f}" for u, f in urls.items()))

n_java = len(glob.glob(str(O / "decompiled" / "sources" / "**" / "*.java"), recursive=True))
a = ["# App analysis (REA + jadx + apktool)\n",
     f"- File: {display}", f"- Package: {pkg}", f"- Launcher activity: {launcher}",
     f"- Decompiled Java files: {n_java}", f"- REA package inspection: {'ok' if ok_pkg else 'FAILED (see rea/*.error.txt)'}",
     f"- Permissions: {len(perms)}  Components: {len(comps)}  URLs: {len(urls)}", "",
     "## Where things are", "",
     "- `rea/*.json`: evidence from the real REA engine (package, classes, launcher class, onCreate, references)",
     "- `decompiled/sources/`: full decompiled Java (jadx); `decompiled/resources/`: resources",
     "- `apktool_out/`: manifest, resources, smali", "- `urls.txt`: hardcoded URLs with the file they appear in", "",
     "## Permissions", ""] + [f"- {p}" for p in perms] + ["", "## Components", ""] + [f"- {k} {n}" for k, n in comps]
(O / "ANALYSIS.md").write_text("\n".join(a) + "\n", encoding="utf-8")

(O / "PROMPT.md").write_text(
    f"# Task\n\n{prompt}\n\n# Project layout\n\nSee `ANALYSIS.md`.\n\n# Instructions for the AI\n\n"
    "1. Read ANALYSIS.md, then rea/*.json and the decompiled sources.\n"
    "2. If REA is available, follow rea-skill/SKILL.md for deeper evidence-based analysis.\n"
    "3. Carry out the task above and output the complete project.\n"
    "4. Work only on apps the user owns or is authorized to modify.\n", encoding="utf-8")
shutil.copytree("rea-skill", O / "rea-skill", dirs_exist_ok=True)
for s in splits:
    if s.name != "base.apk":
        (O / "splits").mkdir(exist_ok=True); shutil.copy(s, O / "splits" / s.name)

shutil.make_archive("out/project", "zip", O)
print("ZIP size:", os.path.getsize("out/project.zip"))
