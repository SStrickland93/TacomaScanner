# Tacoma Scanner

A trouble-code scanner for the 2019 Tacoma that runs on the Hamilton head unit and talks to a
Bluetooth OBD-II adapter (OBDLink MX+ recommended; any ELM327-compatible Bluetooth Classic adapter works).

## What it does

- Connects to the adapter on its own when the head unit starts, and reconnects if the link drops.
- Checks for codes every 30 seconds: **stored** codes (the ones that turn on the check engine light)
  and **pending** codes (seen once, not confirmed yet). You can tap "Check now" to check right away.
- Shows each code with a plain-English meaning and common causes.
- Sends an alert and shows a banner when a new code appears, even if another app is on screen.
- Shows live coolant temperature, battery voltage, speed and RPM.
- Shows whether the check engine light is on.
- Clears codes, but only with the truck stopped and after you confirm.
- Keeps a history of every code it has seen.

## Build the APK with GitHub

1. Create a new repository on GitHub (for example `tacoma-scanner`).
2. Upload everything in this folder, including the hidden `.github` folder. If you upload through the
   website, drag in the folder's contents. Make sure `.github/workflows/build.yml` ends up in the repo.
3. Open the repo's **Actions** tab. The "Build APK" workflow runs on every push (or press **Run workflow**).
4. When it finishes (about 3–5 minutes), open the run and download **TacomaScanner-apk** under Artifacts.
   Unzip it to get `app-debug.apk`.
5. Sideload `app-debug.apk` onto the head unit the same way you installed the lyrics app.

## First run in the truck

1. Plug the adapter into the OBD port (under the dash on the driver's side) and turn the ignition on.
2. Open Tacoma Scanner and allow the Bluetooth and notification permissions.
3. Choose the adapter from the list. If it isn't listed, tap **Search for a new adapter…**
   (on the OBDLink MX+, press its pairing button first), or pair it in the head unit's Bluetooth settings.
4. The status line turns green once it's connected. Codes show up within a few seconds.

## Good to know

- The truck's computers answer on the standard OBD-II diagnostic network, so the app sees the
  engine and transmission codes that turn on the check engine light. ABS, airbag and body codes use
  Toyota-specific requests and aren't included yet.
- Alerts depend on how the Hamilton system shows Android notifications. The in-app banner always works.
- Clearing codes resets the emissions readiness monitors; the truck needs a few days of normal
  driving before it can pass an emissions inspection again.
- The adapter draws a little power when the truck is off. Unplug it if the truck will sit for weeks.
