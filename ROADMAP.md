# Roadmap

What's done, and what we plan to build next. Tick items off as they ship.

## Done (v1.0)

- [x] Silence SIM calls during sleep hours (Android call screening role, no background service)
- [x] Auto-reply SMS with an emergency keyword
- [x] Keyword reply in time → Do Not Disturb off, max volume, looping full-screen alarm
- [x] Strikes for callers who don't reply; block after N strikes
- [x] Only recent callers (or always-ring people) can use the keyword; blocked numbers can't
- [x] "Always ring" list, starred contacts, pick from contacts
- [x] Groups (Family / Friends / Work / custom) with a per-group "Always ring" switch
- [x] Multi-select contact chooser with search
- [x] Number matching ignores +91, spaces and leading 0 (last 10 digits)
- [x] Choose alarm sound: built-in sounds or your own audio file
- [x] Activity log, callers list with reset / block / forget / add to group
- [x] v1.0.1: EMERGENCY replies sent as chat messages (RCS) are caught from the messaging app's notification

## Next up

### 0. Priority: installs blocked by Play Protect (found after v1.0.0)
**Problem:** Google Play Protect's *Enhanced fraud protection* (on by default in India and some other
countries) blocks apps installed from a browser / file manager / chat app if they ask for
`RECEIVE_SMS` or `READ_SMS` (also Notification access and Accessibility). Owlert asks for
`RECEIVE_SMS` to catch the EMERGENCY reply, so the v1.0.0 APK from Releases is blocked with no
"Install anyway" button. USB (`adb install`) still works. Workaround for now is in the README.

Note: since v1.0.1 the full build also asks for **Notification access** (to catch chat/RCS replies),
which is on the same blocked list, so the Lite build would need to drop that too. Chat replies are a
second reason for option A: "call again" works no matter which messaging app the caller uses.

Options for the next version:

| Option | How the emergency gets through | Install blocked? | Notes |
|---|---|---|---|
| **A. Call-again rule** | Auto-SMS says "if it's an emergency, **call again within 2 min**"; a second call from the same number rings loudly | No (only `SEND_SMS`) | Simplest. Works for landlines too. Risk: people who redial out of habit wake you; strikes still apply |
| **B. "Call me on WhatsApp"** (owner's idea) | Auto-SMS says "I'm asleep. If it's an emergency, **call me on WhatsApp**" and WhatsApp calls simply ring normally | No (only `SEND_SMS`) | Owlert only silences SIM calls, so WhatsApp calls already ring by themselves. No filtering, strikes or keyword on WhatsApp. Caller needs WhatsApp + internet. If you use Do Not Disturb at night, WhatsApp must be added as an allowed app |
| **C. Two builds** | Full build (SMS keyword, current) + "Lite" build (A and/or B, no SMS reading) | Lite: no | Gradle product flavors; Releases page offers both APKs with a short "which one?" note |
| **D. Play Store** | Keep everything | No | Needs a Play developer account, privacy policy and Google's approval for SMS permissions, which is usually refused for apps that aren't the default SMS app |

Leaning: **C**, where the Lite build uses **A + B together** ("call again within 2 min, or call me
on WhatsApp"). To check before building: that `SEND_SMS` alone really isn't blocked (build a test
APK and install it from the browser on a phone with fraud protection on).

Also coming: Google's **developer verification** for sideloaded apps (rolling out country by country
from 2026). When it reaches India, the APK may need to be registered to a verified developer account
to install on certified phones. Keep an eye on it.

### 1. Work on every phone brand (found testing on a OnePlus)
On a friend's **OnePlus**, two permissions were refused when allowing them: **Notifications** and
one of **SMS / Chat replies (notification access)**. Other brands (Xiaomi/Redmi/POCO, Oppo,
Realme, Vivo, Motorola) add their own restrictions on top of Android's.

Likely causes to check:
- **Android "Restricted settings"** for apps installed from a file: SMS and Notification access are
  greyed out until App info → ⋮ → *Allow restricted settings*. The menu looks different per brand.
- **Brand-specific blocks:** auto-start / background limits (OnePlus, Xiaomi), battery "deep
  optimisation", extra "Display over other apps" or "Show on lock screen" switches (Xiaomi).
- Some brands hide the notification-access screen or the call screening role under other names.

Plan:
- Test on more phones (borrow friends' phones, or Android emulators for each Android version).
- Detect the brand and show **brand-specific setup steps** in the app, with a button to the right
  settings screen.
- When a permission is refused, explain what to do next instead of failing silently.
- README: a "Setup on your phone brand" section (Samsung, OnePlus, Xiaomi, Oppo/Realme, Vivo, Pixel).
- Owner to note the exact refused permission next time (screenshot).

### 2. Full-screen emergency alarm screen
Today the emergency shows the red full-screen alarm only when the phone is **locked / screen off**.
If the phone is in use, Android shows a normal pop-up notification instead.

Idea: always take over the whole screen, like an incoming call or an alarm clock, with big
**Call back** and **Stop alarm** buttons.

To figure out:
- Android limits apps opening screens from the background. Options: the full-screen notification
  (already used; on Android 14+ only auto-allowed for calling/alarm apps, otherwise the user must
  allow "Full-screen notifications"), or "Display over other apps" (another special permission).
- Which brands block it (ties in with section 1).
- Design: what the screen shows (who, when, their message), snooze or not, how to stop.

### 3. WhatsApp calls (and other internet calls)
Today WhatsApp calls are invisible to the app: Android only lets call screening apps see SIM calls.

Plan:
- Use **Notification access** (`NotificationListenerService`) to notice an incoming WhatsApp call
  notification (`com.whatsapp`, category `call`) during sleep hours.
- If the caller isn't in an always-ring group, **mute the ringer while it rings** and restore it after.
- Match people by **contact name** (WhatsApp shows the name, not the number).
- Optional: SMS auto-reply to saved contacts (number looked up from the name).

Known limits to keep in mind:
- Unknown WhatsApp callers can't be matched by number.
- Fragile: a WhatsApp update can change its notifications.
- Notification access is a "restricted setting" on sideloaded apps, and asking for it also triggers
  the Play Protect install block (see section 0), so this would have to live in the full build only.
- Same approach could later cover Telegram, Signal, Google Meet.

Workarounds until then: WhatsApp → Settings → Privacy → Calls → *Silence unknown callers*, or Samsung
Sleep mode with Do Not Disturb and starred contacts as exceptions.

### 4. New frontend / UI redesign
- Proper visual design and a night-mode-first theme that matches the logo
- Onboarding flow (step-by-step first-run setup instead of a checklist)
- Home dashboard: tonight's summary, a "morning report" of who called while you slept
- Nicer group management (colours/icons per group)
- **Logo refresh:** make the owl more cartoon-style (friendlier, more expressive character) while
  keeping the idea of one eye asleep and one eye watching

### 5. Tell callers when they get a strike
When a caller gets a strike (no emergency reply in time), optionally text them so they know where
they stand, e.g. "1 of 3" or "2 of 3", with a short, **polite** explanation.

- New setting: **Notify callers about strikes**, with three choices:
  - **Off**: never text them (today's behaviour)
  - **Always**: send the text automatically when the strike is added
  - **Ask me**: in the morning, show a notification per strike with **Send warning** / **Don't send**
- Optionally only from a certain strike on (e.g. warn at 2/3, before they get blocked)
- Editable message with placeholders, in the same style as the auto-reply (`{strikes}`, `{max}`, `{keyword}`)
- Optional extra text when the number gets **blocked** (or none at all)
- Respect the SMS cooldown so nobody gets several texts in a row
- Show in the Activity log whether a warning was sent

Draft wording (to refine; must stay polite):
> Hi, your call at {time} wasn't marked as an emergency, so it counts as {strikes} of {max} missed
> night calls. After {max}, calls at night won't come through. If it's ever urgent, just reply
> {keyword} after calling.

Engine notes: the strike is created in `CallFilterEngine.settle()`; it would return a list of
"strike added" events so the Android side can send or queue the text (settlement happens lazily,
so the text may go out at the next call/SMS/app open rather than exactly 2 minutes later, unless a
timer is added).

### 6. Restore Do Not Disturb and volume after an emergency
Today a valid EMERGENCY reply turns **Do Not Disturb off** and sets ring/alarm/notification volume to
**max** for the whole phone, and leaves it that way. Owlert keeps silencing other SIM callers, but
things it doesn't control (WhatsApp calls, other apps' notifications) stay loud for the rest of the night.

Plan:
- Before waking, save the current DND mode, ringer mode and volumes.
- Restore them automatically when the ring-through pass ends (or when the user taps **Stop alarm** and
  says "back to sleep"), unless the user changed them in the meantime.
- Setting: **After an emergency: restore my sleep settings** (on by default) / keep everything loud.
- Show "Sleep settings restored" in the Activity log.

### 7. Other ideas
- Morning summary notification ("3 calls silenced, 1 strike, 0 emergencies")
- Different sleep hours per weekday (e.g. later on weekends)
- Per-group custom auto-reply message (e.g. formal text for Work)
- Import groups from the phone's own contact labels
- Repeat-caller rule: same number calling 3 times in 5 minutes rings through (helps landlines,
  which can't send SMS)
- Strikes that expire after N days
- Export / import settings and groups
- Home-screen widget / quick-settings tile to toggle Owlert
- Translations (Hindi first)
- Publish on Google Play / F-Droid (needs a privacy policy and Play's SMS/call-log permission review)

### 8. iOS version (if possible)
Owner wants an iPhone version one day. What Apple allows today:
- **Not possible on iOS:** silencing a specific call based on our own rules while it rings, sending
  an SMS automatically without the user tapping Send, or reading incoming SMS to spot EMERGENCY.
- **Possible:** a Call Directory extension (block or label numbers from a list), Focus modes with
  allowed contacts, and Apple's built-in "repeated calls" bypass.
- So an iOS app could only be a lighter version: manage block lists and "always ring" people and
  guide the user through setting up Focus. Revisit if Apple opens new APIs.
- Would need a Mac + Xcode and an Apple Developer account (paid) to publish.

## Research / open questions
- Samsung "Call divert to voicemail" API for non-system apps
- Battery impact on One UI over a full week
- iOS: full feature set not feasible today; see section 8 for what a lighter version could do
