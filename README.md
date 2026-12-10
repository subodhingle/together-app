# Together

Together is a lightweight Android app for two people to share daily updates, chat, photos, short videos, and voice notes. It uses Java and XML, runs on Android 5.0 and above, and supports a local preview alongside a self-managed Supabase backend.

## What you can do

- Pair two accounts with a single-use invite code or a saved QR image.
- Share moods and daily routines, set an anniversary, send a heart nudge, and answer a daily question.
- Chat with emoji reactions, typing indicators, and read receipts.
- Share media, browse the gallery, and open previously downloaded attachments offline.
- Queue messages and uploads during a network outage. The app retries during foreground sync and scheduled background jobs.

## Run locally

Install JDK 17 and Android SDK Platform 34, then open the repository in Android Studio and run the `app` configuration. Select **Try on this phone** on the welcome or sign-in screen to explore on one phone without an account. To switch to sharing, choose **Settings → Exit preview**. This deletes the preview content and restores your saved connection.

From the repository root on Windows:

```powershell
.\gradlew.bat testReleaseUnitTest assembleDebug
```

On macOS or Linux:

```sh
./gradlew testReleaseUnitTest assembleDebug
```

The debug APK is at `app/build/outputs/apk/debug/app-debug.apk`. The app uses minimum SDK 21 and target SDK 34. A single APK supports ARM and x86 on both 32-bit and 64-bit devices.

## Host sharing on Supabase

Both phones need the same Supabase project and separate accounts.

1. Create a Free project in the [Supabase dashboard](https://supabase.com/dashboard). Check the [plan limits](https://supabase.com/pricing) if you expect to share a lot of media.
2. In the project SQL Editor, run [`supabase/schema.sql`](supabase/schema.sql) once. It creates the room and event tables, row-level security policies, and a private media bucket.
3. To set up two people without sending email, open **Authentication → Users → Add user → Create new user**. For each person, enter their email address and a distinct password of at least eight characters, then select **Auto Confirm User**. Anyone who already has a confirmed account can use their existing password.
4. On each phone, choose **Connect to Supabase** and enter the project HTTPS URL and its **publishable key**. Keep administrative keys and database credentials on the server.
5. Sign in on both phones. On the first phone, choose **Create our space** and **Invite your partner**. On the other phone, enter the code or scan a saved image of the QR. The invite expires after 10 minutes.

If **Create account** reports an email limit, use **Sign in** with a confirmed account from step 3. Supabase's built-in sender accepts project-team addresses and limits delivery to two emails per project per hour. For public email sign-up, configure a sender through [Supabase's custom SMTP settings](https://supabase.com/docs/guides/auth/auth-smtp). For a private installation, you can turn off public sign-ups and anonymous sign-ins after creating the two accounts.

### Optional media cleanup

Run [`supabase/retention.sql`](supabase/retention.sql) and deploy [the `together-retention` Edge Function](supabase/functions/together-retention/index.ts) with gateway JWT verification disabled. Set a randomly generated `TOGETHER_CRON_SECRET` in the function's secrets. Configure a daily Supabase Cron job to send a POST request to `https://PROJECT.supabase.co/functions/v1/together-retention` with that secret in the `x-together-cron` header. Keep the value in Supabase Vault or private scheduler configuration.

Before deploying the worker, update its Supabase SDK to a version that resolves a patched `@supabase/auth-js`. Review the [dependency advisory](https://github.com/advisories/GHSA-8r88-6cj9-9fh5). After deployment, check the function logs and verify deletion using test attachments.

## Privacy and current limits

- The private bucket and room policies limit direct access to room members. Verify this on your hosted project before sharing real data.
- **Encrypted text** uses a shared passphrase for new chat messages and daily answers after it is enabled. Media, routines, and message metadata remain accessible to privileged backend users. Share the passphrase privately and enter it independently on both phones.
- The optional PIN locks the app interface. The cache and session credentials rely on Android app-private storage. Logout clears local data and leaves the server session active. Screenshot protection covers the main activity. Use test data while evaluating these privacy limits.
- Media cleanup is scheduled and processes up to 200 items per run. An object left behind by an interrupted upload can remain in storage.
- Photos are resized to a longest edge of 1600 px. Choose MP4 videos up to 720p, 60 seconds, and 20 MB. Voice notes are capped at two minutes.
- Pairing can scan a saved QR image. The current build provides an app PIN, with live camera scanning, biometrics, profile photos, and location sharing outside its scope.

## Build a signed release

Create a local `signing.properties` with `storeFile`, `storePassword`, `keyAlias`, and `keyPassword`. Keep the keystore and signing properties private. Updates to an installed release need the same signing key.

```powershell
.\gradlew.bat testReleaseUnitTest assembleRelease bundleRelease
```

The APK and AAB are written under `app/build/outputs`. The APK is the file to install on Android.

## Verify your setup

Run the unit tests, then pair two test accounts on separate devices. Check that the invite is consumed, a third account cannot read either partner's messages or attachments, and queued items sync after reconnecting. If you enabled retention, verify the scheduled job against test files.
