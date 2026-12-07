import os, shutil, subprocess, tempfile, zipfile, glob
from flask import Flask, request, send_file, render_template_string, abort

app = Flask(__name__)
app.config["MAX_CONTENT_LENGTH"] = 500 * 1024 * 1024

PAGE = """<!doctype html><html lang=ar dir=rtl><meta charset=utf-8>
<meta name=viewport content="width=device-width,initial-scale=1,viewport-fit=cover">
<meta name=theme-color content="#0b1020"><title>APK Studio</title>
<style>
:root{--bg:#0b1020;--card:#141b34;--line:#26305a;--txt:#e8ecff;--mut:#8b96c9;--a:#6c8cff;--b:#9b6cff}
*{box-sizing:border-box}body{margin:0;min-height:100vh;background:radial-gradient(1200px 600px at 80% -10%,#1e2a66 0,transparent 60%),var(--bg);
color:var(--txt);font-family:system-ui,-apple-system,"Segoe UI",Tahoma,sans-serif;padding:max(16px,env(safe-area-inset-top)) 16px 32px}
.wrap{max-width:560px;margin:auto}.logo{width:64px;height:64px;border-radius:18px;background:linear-gradient(135deg,var(--a),var(--b));
display:grid;place-items:center;font-size:30px;margin:24px 0 12px;box-shadow:0 10px 30px #6c8cff55}
h1{margin:0 0 4px;font-size:26px}p.s{margin:0 0 20px;color:var(--mut)}
.card{background:var(--card);border:1px solid var(--line);border-radius:18px;padding:18px}
label{display:block;font-size:14px;color:var(--mut);margin:14px 0 6px}
.drop{border:2px dashed var(--line);border-radius:14px;padding:22px;text-align:center;cursor:pointer;color:var(--mut)}
.drop.has{border-color:var(--a);color:var(--txt)}.drop input{display:none}
textarea{width:100%;background:#0e1430;color:var(--txt);border:1px solid var(--line);border-radius:12px;padding:12px;font:inherit;resize:vertical}
button{width:100%;margin-top:18px;padding:14px;border:0;border-radius:12px;font-size:17px;font-weight:600;color:#fff;
background:linear-gradient(135deg,var(--a),var(--b));cursor:pointer}button:disabled{opacity:.6}
.note{margin-top:14px;font-size:12px;color:var(--mut);text-align:center}
.steps{display:flex;gap:8px;margin:0 0 16px;font-size:12px;color:var(--mut)}.steps span{flex:1;text-align:center;padding:8px 4px;border:1px solid var(--line);border-radius:10px}
</style>
<div class=wrap><div class=logo>&#128230;</div><h1>APK Studio</h1>
<p class=s>ارفع APK أو XAPK، اكتب البرومت، وخد المشروع كامل في ZIP.</p>
<div class=steps><span>1 &middot; ارفع</span><span>2 &middot; البرومت</span><span>3 &middot; ZIP</span></div>
<form class=card method=post action=/process enctype=multipart/form-data id=f>
<label class=drop id=d><input type=file name=file accept=".apk,.xapk" required id=i><span id=t>اضغط لاختيار ملف APK / XAPK</span></label>
<label>البرومت</label><textarea name=prompt rows=7 required placeholder="اكتب اللي عايز الذكاء الاصطناعي يعمله في المشروع"></textarea>
<button id=b>طلّع ZIP</button>
<div class=note>للتطبيقات اللي تملكها أو عندك إذن بتحليلها وتعديلها فقط.</div></form></div>
<script>
const i=document.getElementById('i'),t=document.getElementById('t'),d=document.getElementById('d');
i.onchange=()=>{if(i.files[0]){t.textContent=i.files[0].name;d.classList.add('has')}};
document.getElementById('f').onsubmit=()=>{const b=document.getElementById('b');b.disabled=true;b.textContent='جاري الفك... ممكن ياخد دقايق';setTimeout(()=>{b.disabled=false;b.textContent='طلّع ZIP'},120000)};
</script></html>"""

REA = os.path.join(os.path.dirname(os.path.abspath(__file__)), "rea")

def sh(cmd, timeout=300):
    r = subprocess.run(cmd, timeout=timeout, capture_output=True, text=True)
    return (r.stdout or "") + (r.stderr or "")

def run(cmd, timeout=900):
    subprocess.run(cmd, check=True, timeout=timeout,
                   stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)

def pick_apk(folder):
    apks = glob.glob(os.path.join(folder, "**", "*.apk"), recursive=True)
    if not apks:
        abort(400, "No APK inside file")
    return max(apks, key=os.path.getsize)

@app.get("/")
def index():
    return render_template_string(PAGE)

@app.post("/process")
def process():
    f = request.files.get("file")
    prompt = (request.form.get("prompt") or "").strip()
    if not f or not f.filename.lower().endswith((".apk", ".xapk")) or not prompt:
        abort(400, "Need .apk/.xapk and a prompt")
    work = tempfile.mkdtemp()
    try:
        src = os.path.join(work, "input" + os.path.splitext(f.filename)[1].lower())
        f.save(src)
        apk = src
        if src.endswith(".xapk"):
            xdir = os.path.join(work, "xapk")
            with zipfile.ZipFile(src) as z:
                z.extractall(xdir)
            apk = pick_apk(xdir)
        proj = os.path.join(work, "project")
        os.makedirs(proj)
        # REA skill: fingerprint -> decompile (jadx) -> API/endpoint search
        fp = sh(["bash", REA + "/fingerprint.sh", src], 300)
        run(["bash", REA + "/decompile.sh", "--deobf", "-o",
             os.path.join(proj, "decompiled"), src])
        apis, paths = "", ""
        for sd in glob.glob(os.path.join(proj, "decompiled", "**", "sources"), recursive=True):
            apis += sh(["bash", REA + "/find-api-calls.sh", sd, "--all"], 300)
            paths += sh(["bash", REA + "/find-api-calls.sh", sd, "--paths"], 300)
        run(["java", "-jar", "/opt/apktool.jar", "d", apk, "-f",
             "-o", os.path.join(proj, "apktool_out")])
        with open(os.path.join(proj, "ANALYSIS.md"), "w", encoding="utf-8") as a:
            a.write("# App analysis (REA skill)\n\n## Fingerprint\n```\n" + fp +
                    "\n```\n\n## API calls and URLs\n```\n" + apis[:300000] +
                    "\n```\n\n## Endpoint-shaped paths\n```\n" + paths[:100000] + "\n```\n")
        with open(os.path.join(proj, "PROMPT.md"), "w", encoding="utf-8") as p:
            p.write("# Task\n\n" + prompt + "\n\n# Project layout\n\n"
                    "- `ANALYSIS.md`: framework fingerprint, HTTP stack, API endpoints\n"
                    "- `decompiled/`: decompiled Java/Kotlin and resources (jadx)\n"
                    "- `apktool_out/`: manifest, resources, smali\n\n"
                    "# Instructions for the AI\n\n"
                    "Read ANALYSIS.md first, then the sources, then carry out the task above. "
                    "Output the full modified project.\n")
        out = os.path.join(work, "project.zip")
        shutil.make_archive(out[:-4], "zip", proj)
        return send_file(out, as_attachment=True, download_name="project.zip")
    except subprocess.TimeoutExpired:
        abort(504, "Timed out")
    except subprocess.CalledProcessError:
        abort(500, "Decompile failed")

if __name__ == "__main__":
    app.run(host="0.0.0.0", port=int(os.environ.get("PORT", 8080)))
