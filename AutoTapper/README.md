# Simple Auto Tapper

2/3/4 floating buttons -> manual single tap + countdown-based single tap.

## APK banana (2 tareeke)
**A) Android Studio**: Folder open karo -> Sync -> Build > Build APK(s). (Debug APK auto-signed hota hai.)
Signed release ke liye: Build > Generate Signed Bundle/APK.

**B) GitHub Actions (bina PC setup)**: Is folder ko ek GitHub repo me push karo ->
Actions tab -> "Build APK" -> Run workflow -> Artifacts se `AutoTapper-apk` download karo (signed release APK).

## Phone par setup
1. APK install karo (Unknown sources allow).
2. App kholo -> 2/3/4 buttons chuno, har button ke seconds likho.
3. "Overlay permission do" -> app ke liye ON.
4. "Accessibility service ON karo" -> Simple Auto Tapper -> ON.
   (Android 13+: grey ho to App info -> ⋮ -> Allow restricted settings.)
5. START dabao. Buttons drag karke target par rakho.

## Use
- Click = ek tap | Drag = move | Long-press = countdown start/cancel
