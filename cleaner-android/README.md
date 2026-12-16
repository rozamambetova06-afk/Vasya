# ЧИСТО — Android cleaner MVP

Offline Android app. No account, API, cloud or AI.

The user chooses a folder through Android Storage Access Framework. The app scans accessible files for APK installers, large files (500 MB+) and exact duplicate content (SHA-256). Deletion requires explicit selection and confirmation. App management opens Android's system settings because Android does not permit silent uninstall or unrestricted cache clearing for ordinary apps.

Build: `gradle assembleDebug` (JDK 17, Android SDK 35).

CI trigger marker: first APK build.