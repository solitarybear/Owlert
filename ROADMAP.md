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

## Next up

### 1. WhatsApp calls (and other internet calls)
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
- Notification access is a "restricted setting" on sideloaded apps.
- Same approach could later cover Telegram, Signal, Google Meet.

Workarounds until then: WhatsApp → Settings → Privacy → Calls → *Silence unknown callers*, or Samsung
Sleep mode with Do Not Disturb and starred contacts as exceptions.

### 2. New frontend / UI redesign
- Proper visual design and a night-mode-first theme that matches the logo
- Onboarding flow (step-by-step first-run setup instead of a checklist)
- Home dashboard: tonight's summary, a "morning report" of who called while you slept
- Nicer group management (colours/icons per group)
- **Logo refresh:** make the owl more cartoon-style (friendlier, more expressive character) while
  keeping the idea of one eye asleep and one eye watching

### 3. Tell callers when they get a strike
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

### 4. Other ideas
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

### 5. iOS version (if possible)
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
- iOS: full feature set not feasible today; see section 5 for what a lighter version could do
