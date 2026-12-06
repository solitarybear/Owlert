<p align="center"><img src="docs/logo.svg" width="128" alt="Owlert logo: a half-asleep owl"></p>

<h1 align="center">Owlert</h1>

<p align="center"><b>Sleep through the night without missing a real emergency.</b></p>

An Android app that silences calls during your sleep hours, texts each caller an auto-reply, and
wakes you with a loud alarm only if they reply **EMERGENCY**.

## How it works

1. Someone calls at night → your phone **stays silent** (the call goes to voicemail) and they get an SMS:
   > I'm asleep and my phone is on silent. If this is an emergency, reply EMERGENCY within 2 min and
   > my phone will ring loudly.
2. They reply **EMERGENCY** in time → Do Not Disturb turns off, volume goes to max, a looping alarm
   plays over your lock screen, and their calls ring through for 15 minutes.
3. They don't reply → **1 strike**. After **3 strikes** their number is blocked at night.

Only people who just called you (or people you chose) can wake you with the keyword. Strangers and
blocked numbers can't.

## Features

- Sleep hours you choose (crossing midnight is fine)
- Custom auto-reply text and emergency keyword
- **Groups** (Family, Friends, Work, or your own) with an "Always ring" switch per group
- Always-ring list, starred contacts, multi-select contact picker
- Strikes and blocking, with reset / unblock / forget
- Pick the alarm sound, including your own audio file
- Activity log of everything that happened
- Works with `+91`, spaces or a leading `0`: it's the same number
- No background service, so battery savers (One UI included) can't kill it

## Download & install

1. Open the [**Releases**](../../releases) page and download the latest `Owlert-vX.Y.Z.apk`
   on your Android phone (**Android 10 or newer**).
2. Open the file. If asked, allow your browser or file manager to **install unknown apps**.
3. If Google Play Protect warns about an unknown app, choose **More details → Install anyway**.
   This happens with any app installed outside the Play Store.

### "App blocked to protect your device"?
In some countries (India included) Google Play Protect has **Enhanced fraud protection**: it blocks
apps installed from a browser, file manager or chat app if they can **read incoming SMS**, because
scam apps use that to steal bank OTPs. Owlert needs it to see the **EMERGENCY** reply, so it gets
blocked, and there is no "Install anyway" button. The app is not harmful; it never reads other SMS
and has no internet permission (the code is all here to check).

Two ways to install it anyway:

- **Pause Play Protect for a minute:** Play Store → your profile picture → **Play Protect** → ⚙️ →
  turn off **Scan apps with Play Protect** → install Owlert → **turn it back on**. Only do this if
  you trust the app.
- **Install over USB from a computer** (developers): turn on USB debugging, then
  `adb install Owlert-vX.Y.Z.apk`. Play Protect doesn't apply this block to USB installs.

A version that installs without this block is on the [roadmap](ROADMAP.md).

## First-run setup

Open the app; the **Home** tab has a checklist with an **Allow** button for each item:

| Item | Why | |
|---|---|---|
| Call screening role | Lets the app silence or block calls. On Samsung it's called *Caller ID & spam protection app* | Required |
| SMS | Send the auto-reply and read EMERGENCY replies | Required |
| Notifications | Show the emergency alarm | Required |
| Do Not Disturb access | Lets an emergency turn DND off | Recommended |
| Chat replies (Notification access) | Catch EMERGENCY replies sent as **chat messages** (RCS, the blue bubbles in Google Messages), which don't arrive as SMS | Recommended |
| Contacts | Screen calls from saved contacts too, show names, use groups, match chat replies to callers | Recommended |
| Full-screen alerts | Alarm over the lock screen | Recommended |
| Unrestricted battery | Stops the phone putting the app to sleep | Recommended |

> **"Restricted setting" when allowing SMS?** Android does this for apps installed outside the Play
> Store. Open **App info → ⋮ (top right) → Allow restricted settings**, then tap Allow again.

Then turn on the switch at the top, and press **Test emergency alarm** to check you'll hear it.

## Known limits

- **Play Protect may block the install** in some countries because the app reads SMS replies; see
  [above](#app-blocked-to-protect-your-device).
- **WhatsApp and other internet calls aren't screened.** Android only lets apps screen SIM calls.
  This is planned; see the [roadmap](ROADMAP.md).
- Landlines can't receive or send SMS, so add family landlines to a group with "Always ring" on.
- **Chat (RCS) replies** are read from the Google Messages / Samsung Messages notification, so they
  only work with Notification access on. The notification shows a saved contact's **name** (Owlert
  matches it to the caller through your contacts) or an unsaved sender's **number**.
- Hidden numbers are silenced at night with no SMS (there's no number to text).
- Auto-replies are normal SMS and use your SMS plan.

## Privacy

Everything stays on your phone. The app has no internet permission, no accounts, no analytics.
SMS and messaging-app notifications are only checked for your emergency keyword; anything else is
ignored straight away and never saved. Notifications from other apps are ignored completely.
Call history, groups and settings are stored only in the app's private storage.

## For developers

The Android project is in [`Owlert/`](Owlert):

```bash
cd Owlert
./gradlew testDebugUnitTest   # rule-engine unit tests
./gradlew assembleDebug       # app/build/outputs/apk/debug/app-debug.apk
```

- Call rules: `core/CallFilterEngine.kt` (pure Kotlin, fully unit-tested)
- Call screening: `telephony/SleepCallScreeningService.kt`
- Emergency replies: `telephony/SmsReceiver.kt`
- Alarm: `alarm/EmergencyAlarm.kt`

Publishing a release: see [docs/RELEASING.md](docs/RELEASING.md). Original design notes:
[docs/idea.md](docs/idea.md). Future plans: [ROADMAP.md](ROADMAP.md).

## License

[MIT](LICENSE): free to use, change and share, as long as the copyright notice stays.
