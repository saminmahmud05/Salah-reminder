# Salah Reminder & Tracker (Android APK via GitHub Actions)

## How to build your `.apk` without Android Studio
1. Create a free repository on [GitHub](https://github.com/new).
2. Unzip this folder and upload all files (including `.github/workflows/build.yml`) to the repository.
3. Open the **Actions** tab in your GitHub repository and wait ~2 minutes for **Build Android APK** to finish.
4. Click the finished workflow run and download **Salat-Jamat-Reminder-APK** (`app-debug.apk`) to install on your Android phone.

## How to update features later
- Edit `app/src/main/assets/index.html` directly on GitHub and commit.
- GitHub Actions will automatically build a new `.apk` with an incremented version number so you can install it over the existing app without losing your saved data.
