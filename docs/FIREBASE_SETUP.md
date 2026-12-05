# Two phones: Firebase setup

The app works on one phone without any of this. To use **two phones** (yours and hers), each with its own
account, the app needs a free Firebase project. You do this once, on your PC. It takes about 15 minutes.

> `app/google-services.json` is private. It is listed in `.gitignore` and must never be committed.
> Without it the app still builds; it just says "Sharing is off in this build" under **Account**.

## 1. Create the Firebase project

1. Open <https://console.firebase.google.com> and sign in with your Google account.
2. **Create a project** (any name, for example a neutral one). You can turn **Google Analytics off**.
3. The free **Spark** plan is enough.

## 2. Add the Android app and download the config

1. In the project, click **Add app → Android**.
2. **Android package name:** `com.example.nam` (exactly). The nickname is optional. The SHA-1 is not needed.
3. Click **Register app**, then **Download google-services.json**.
4. Put the file here: `D:\AndroidStudio\Nam\app\google-services.json`
   (next to `app\build.gradle.kts`). Skip the remaining "add the SDK" steps: the project already has them.

## 3. Turn on email sign-in

1. **Build → Authentication → Get started**.
2. **Sign-in method → Email/Password → Enable → Save** (leave "Email link" off).

## 4. Create the database and protect it

1. **Build → Firestore Database → Create database**.
2. Pick a location close to you (for example `europe-west` or `eur3`). It cannot be changed later.
3. Choose **Start in production mode**.
4. Open the **Rules** tab, delete everything there, paste the whole content of `firestore.rules`
   from the project folder, and click **Publish**.

   These rules make sure only the two linked people can see or change a shared space, nobody can list
   other people's data, and an invite code works once, for 7 days.

## 5. Build and install

1. In Android Studio: **File → Sync Project with Gradle Files**, then run the app as usual.
   The build output no longer prints "google-services.json not found".
2. For her phone: **Build → Build App Bundle(s) / APK(s) → Build APK(s)**, send
   `app\build\outputs\apk\debug\app-debug.apk` to her phone and install it (allow "install unknown apps"
   when asked), or install it with `adb install` while her phone is connected.

## 6. Link the two phones

**On your phone**

1. Open the app (your secret word), go to **History → Account and sharing**.
2. **Create an account** → your name, email, a password (6+ characters) → **His phone** → **Create account**.
3. Tap **Invite your partner**. A code like `ABCD-EFGH` appears. Give it to her (it works once, for 7 days).

**On her phone**

1. Open the app. The first time it asks her to **choose her own secret word** (it stays on her phone only).
2. **History → Account and sharing → Create an account** → her name, her email, her password → **Her phone**.
3. Type your code → **Link**.

Both phones now show **Linked**.

**More than one partner (your phone only):** in **Account and sharing** tap **Add a partner** to get a new
code for each one. Every partner has her own private space: she sees only her own data and what you share
with her, never that anyone else exists. With two or more partners a small name button appears under the
title on Today, Calendar and History: tap it to choose whose cycle and log you are looking at. Periods,
predictions, habits, Intimacy entries, reminder switches and exports all follow that choice; **Export
everything** asks for one partner or all (one folder each). Tap a partner to **Unlink**: everything shared
with her is deleted from the cloud and from both phones (her own periods and day logs stay on her phone).
The data that was on your phone before you linked goes to the first partner who links.

## Good to know

- Each phone keeps its own secret word. The word is never uploaded.
- Data in Firestore is protected by the rules and by Google's encryption at rest, but it is not end-to-end
  encrypted: as the owner of the Firebase project you could see it in the console. Protect your Google
  account with 2-step verification.
- What is shared: period days, the usual lengths, each day's log (flow, mood, symptoms, habits, note) and
  the Intimacy entries. Each phone keeps a full copy, so the app works offline and sends changes later.
  The first time a phone links, the data it already had is joined with the shared data (nothing is lost).
  If both phones change the same thing at the same moment, the last change wins.
- Optional, to check the rules yourself: install Node.js and Java, then in `firestore-tests/` run
  `npm install` and `npm test` (it starts the local Firestore emulator; it should say "0 failed").
  `npm run test:app` runs the app's own sign-up, invite, link and sharing test against local emulators
  (no real project needed; on Windows run it from Git Bash).
