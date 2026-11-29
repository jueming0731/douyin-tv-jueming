# Working on this project

- Start with README.md, docs/项目状态.md and docs/电视端交互设计.md.
- Use docs/构建与验证.md for builds and checks, and docs/发布与更新.md for Releases. Earlier builds and retired experiments are in docs/archive.
- Production extensions are in work/carplay-tv-hook/src. Restore the native tree with scripts/prepare.py; do not publish the full decoded APK.
- Keep signing keys, APKs, device/account captures, SDKs and emulator disks out of Git. Never regenerate the existing signing key silently.
- Build offline with work/carplay-tv-hook/build-offline.sh. Tool configuration belongs in .local; no absolute user paths in tracked configuration.
- Do not contact or install to a television as part of a build, migration or offline check. Deployment is a separate user-requested action.
- Preserve the interaction contract. Use 1920x1080 when simulating the actual television application viewport.
- Distinguish fixture checks, component harness runs, full application online runs and actual television observations. Do not claim black-frame or playback bugs are fixed based only on mocks or source inspection.
- The original package contains ARM32 native libraries only. An ABI directory rename does not convert them to ARM64.
