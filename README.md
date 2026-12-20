# QuadAtmosDSP

System-wide Android Kotlin + Jetpack Compose acoustic DSP companion built for the **Samsung Galaxy Tab A9+** (Snapdragon 695, 1.2W Quad Speakers, 3.5mm jack, One UI 7/8 Android 15/16) to run alongside **One UI Dolby Atmos**.

## Cloud Build (GitHub Actions)

1. Upload or push these files to a GitHub repository.
2. Open the **Actions** tab and run **Build QuadAtmosDSP Debug APK** (or push to `main` / `master`).
3. Download the `QuadAtmosDSP-debug-apk` artifact and install `app-debug.apk` on your Tab A9+.

## Unlock Enhanced YouTube / Browser Hook (Optional)

Run once via ADB or Shizuku shell:

```bash
adb shell pm grant com.taba9plus.quadatmosdsp android.permission.DUMP
```

## One UI Battery Guard

In the app top bar, tap **Fix One UI Background Sleep** and set **QuadAtmos DSP** to **Unrestricted** so Samsung Freecess does not suspend the audio engine in the background.
