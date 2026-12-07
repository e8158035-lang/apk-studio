# APK Prompt Tool
Upload APK/XAPK -> jadx + apktool -> write a prompt -> ZIP (project + PROMPT.md).
For apps you own or are authorized to analyze.

## Setup
1. Deploy `server/` (Dockerfile) on Render / Railway / Fly.io, get an HTTPS URL.
2. In the GitHub repo: Settings > Secrets and variables > Actions > Variables > add `SERVER_URL` = that URL.
3. Push to `main` (or run the workflow). The APK is published in Releases.
4. Direct link: https://github.com/<user>/<repo>/releases/latest/download/ApkPromptTool.apk

## Analysis engine
The server uses the Apache-2.0 `android-reverse-engineering-skill` scripts (`server/rea/`):
fingerprint (framework / HTTP stack / SDKs), jadx decompile, API-endpoint search.
Output ZIP: `ANALYSIS.md`, `PROMPT.md`, `decompiled/`, `apktool_out/`.
