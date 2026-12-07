# APK Studio
Android app (no server). Pick an APK/XAPK, write a prompt, get a ZIP with:
`ANALYSIS.md` (fingerprint, manifest, libraries, URLs), `PROMPT.md`, `extracted/`, `rea-skill/`.

Analysis runs fully on the device, following the fingerprint-first method of the REA skill
(https://github.com/morluto/rea, MIT; its SKILL.md and references are bundled unmodified in `rea-skill/`).
Use only on apps you own or are authorized to analyze.

Download: https://github.com/e8158035-lang/apk-studio/releases/latest/download/ApkPromptTool.apk

## Full analysis with the real REA engine (no server of your own)
GitHub runs it for you: Actions > "REA Analyze" > Run workflow, paste a direct link to the APK/XAPK and your prompt.
Or upload the file to `input/` (+ `input/prompt.txt`). The workflow installs REA (npm `rea-agents`), the JADX engine,
jadx and apktool, then publishes `project.zip` in Releases (tag `analysis-N`).
