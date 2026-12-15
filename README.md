# TradeMaster AI - Android Demo

A minimal native Android demo shell for TradeMaster AI. It displays sample Iran stock-market and FX values, illustrative signals, and a risk panel.

## Safety
- All displayed market values are fictional demo data.
- No brokerage or broker connection is implemented.
- No real orders can be placed.

## Build APK using GitHub Actions (phone-only workflow)
1. Create a GitHub repository.
2. Upload the **contents** of this folder (not this ZIP file) to the repository root.
3. Open the repository's Actions tab and enable Actions if prompted.
4. Select **Build TradeMaster APK** and tap **Run workflow**.
5. Open the completed workflow run, scroll to Artifacts, and download `TradeMaster-AI-Demo-APK`.
6. Extract the artifact ZIP; install `app-debug.apk` on Android.

The workflow also runs automatically on pushes to the main or master branch.
