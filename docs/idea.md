# Android Call Filter Automation — Build Guide
**Status:** ~75% complete — logic defined, multiple build paths outlined; Samsung-specific blocking workaround and Termux testing need practical verification

---

## Table of Contents
1. [What the System Does](#what-the-system-does)
2. [Build Paths Overview](#build-paths-overview)
3. [Path A: Tasker (Paid, Visual)](#path-a-tasker-paid-visual)
4. [Path B: MacroDroid (Free, Visual)](#path-b-macrodroid-free-visual)
5. [Path C: Termux + Python (Free, Code)](#path-c-termux--python-free-code)
6. [Path D: Native Kotlin (Free, Code)](#path-d-native-kotlin-free-code)
7. [Samsung-Specific Configurations](#samsung-specific-configurations)
8. [Logic Flow Diagram](#logic-flow-diagram)
9. [Permission Requirements](#permission-requirements)

---

## What the System Does

### The Problem
You want your phone to automatically handle incoming calls during sleep hours — sending an auto-reply, tracking repeat callers, and blocking those who abuse the system.

### The Logic

```
[ Incoming Call During Sleep Hours ]
              │
              ▼
     Ringtone instantly MUTED
              │
              ▼
  Auto-SMS sent to caller:
  "Sleeping. Reply 'EMERGENCY' to wake me."
              │
    ┌─────────┴──────────┐
    ▼                    ▼
[ Replies         [ No reply within
'EMERGENCY' ]      2 minutes ]
    │                    │
    ▼                    ▼
 Phone rings       Call silently
 at MAX volume     goes to voicemail
                         │
                         ▼
                  +1 Strike added
                  for that number
                         │
               ┌─────────┴──────────┐
               ▼                    ▼
         Strikes ≥ 3?          Strikes < 3?
               │                    │
               ▼                    ▼
        Number BLOCKED         Do nothing
        (or sent to            (track for
         voicemail)             future calls)
```

### Key Variables

| Variable | Purpose |
|----------|---------|
| `%SleepingHours` | Time window when automation is active (e.g., 22:00–07:00) |
| `%Strikes_<number>` | Per-caller counter tracking non-emergency calls |
| `EMERGENCY` | Keyword that callers text back to bypass silent mode |

---

## Build Paths Overview

| Path | Cost | Coding Required? | Setup Time | Best For |
|------|------|------------------|------------|----------|
| **Tasker** | ~₹300 ($3.49) | No (visual blocks) | 30–45 min | Powerful, reliable, native integration |
| **MacroDroid** | Free (up to 7 macros) | No (visual blocks) | 20–30 min | Quick, free, simple setup |
| **Termux + Python** | Free | Yes (Python) | 45–60 min | Coders who want script-level control |
| **Native Kotlin** | Free | Yes (Kotlin/Java) | Several hours | Full app with icon, complete control |

---

## Path A: Tasker (Paid, Visual)

### Installation
1. Purchase and download **Tasker** from Google Play Store.
2. Grant permissions: SMS, Phone/Calls, Contacts, Do Not Disturb.
3. Disable battery optimization for Tasker (see Samsung section below).

### Profiles & Tasks to Create

#### Profile 1 — Sleep Time Call Trigger

| Step | Action |
|------|--------|
| 1 | Profiles tab → `+` → **Time** → Set sleep window (e.g., 22:00–07:00) |
| 2 | Long-press time context → **Add** → **State** → **Phone** → **Call** |
| 3 | Type: **Incoming**. Leave number blank (all callers). |

#### Task 1 — Sleep Call Filter

Add these actions **in order**:

| # | Category | Action | Details |
|---|----------|--------|---------|
| 1 | Audio | Ringer Volume | Level: **0** |
| 2 | Phone | Send SMS | Number: `%CNUM` (auto-fills caller's number) |
| | | | Message: `"I am sleeping. If not urgent, call back later. If emergency, reply EMERGENCY."` |
| 3 | Variables | Variable Set | Name: `%Strikes_%CNUM` |
| | | | To: `%Strikes_%CNUM + 1` |
| | | | ☑ Do Maths |
| 4 | Task | If | Condition: `%Strikes_%CNUM` ≥ 3 |
| 5 | Phone | Block/Divert | Number: `%CNUM` → Voicemail |

#### Profile 2 — Emergency Bypass

| Step | Action |
|------|--------|
| 1 | Profiles → `+` → **Event** → **Phone** → **Received Text** |
| 2 | Type: **SMS**. Content: `EMERGENCY` (exact word). |

#### Task 2 — Wake Up Alarm

| # | Category | Action | Details |
|---|----------|--------|---------|
| 1 | Audio | Do Not Disturb | Allow All |
| 2 | Audio | Ringer Volume | Level: **15** (max) |
| 3 | Media | Play Audio | Select loud ringtone/alarm file |

---

## Path B: MacroDroid (Free, Visual)

**Limitation:** Free version allows up to 7 macros. You'll need approximately 3–4 macros for this system.

### Macros to Build

#### Macro 1 — Night Call Handler

| Trigger | Action |
|---------|--------|
| **Incoming Call** (any number) | 1. Set Ringer Volume → 0 |
| **AND** Time: 22:00–07:00 | 2. Send SMS → `[call_number]` with emergency message |
| | 3. Set Variable `strikes_[call_number]` = `[strikes_[call_number]] + 1` |
| | 4. If `strikes_[call_number]` ≥ 3 → Block number |

#### Macro 2 — Emergency SMS Listener

| Trigger | Action |
|---------|--------|
| **SMS Received** containing "EMERGENCY" | 1. Set Ringer Volume → Max |
| | 2. Play alarm sound |

---

## Path C: Termux + Python (Free, Code)

### Installation

```bash
# Download Termux from F-Droid (NOT Google Play Store)
# Install Termux:API companion app from F-Droid

# Inside Termux terminal:
pkg update && pkg upgrade
pkg install python termux-api
```

### Python Script (`call_filter.py`)

```python
import subprocess
import json
import time
import os

# Per-caller strike tracker
strike_tracker = {}

# Configuration
SLEEP_START = 22  # 10 PM
SLEEP_END = 7     # 7 AM
EMERGENCY_KEYWORD = "EMERGENCY"
MAX_STRIKES = 3

def is_sleep_hours():
    """Check if current time falls within sleep window."""
    now = time.localtime()
    hour = now.tm_hour
    if SLEEP_START > SLEEP_END:
        # Spans midnight (e.g., 22:00 to 07:00)
        return hour >= SLEEP_START or hour < SLEEP_END
    return SLEEP_START <= hour < SLEEP_END

def mute_ringer():
    subprocess.run(['termux-volume', 'ringer', '0'])

def max_ringer():
    subprocess.run(['termux-volume', 'ringer', '15'])

def send_sms(number, message):
    subprocess.run(['termux-sms-send', '-n', number, message])

def get_call_info():
    result = subprocess.run(
        ['termux-telephony-callinfo'],
        capture_output=True, text=True
    )
    if result.returncode == 0 and result.stdout.strip():
        return json.loads(result.stdout)
    return None

def read_recent_sms():
    result = subprocess.run(
        ['termux-sms-list'],
        capture_output=True, text=True
    )
    if result.returncode == 0 and result.stdout.strip():
        return json.loads(result.stdout)
    return []

def block_number(number):
    # Samsung workaround: log to file for manual block list review
    with open('blocked_numbers.txt', 'a') as f:
        f.write(f"{number}\n")
    print(f"BLOCKED: {number} (3 strikes reached)")

def main():
    print("Call Filter started. Monitoring...")
    last_checked_call = None

    while True:
        if is_sleep_hours():
            call_data = get_call_info()
            if call_data and call_data.get('status') == 'RINGING':
                caller = call_data.get('number', 'Unknown')

                # Avoid re-processing same ringing call
                if caller != last_checked_call:
                    last_checked_call = caller
                    print(f"Incoming: {caller}")

                    # Mute immediately
                    mute_ringer()

                    # Send auto-reply
                    msg = f"I'm sleeping. Reply '{EMERGENCY_KEYWORD}' if this is urgent."
                    send_sms(caller, msg)

                    # Increment strikes
                    strike_tracker[caller] = strike_tracker.get(caller, 0) + 1
                    print(f"  Strikes: {strike_tracker[caller]}/{MAX_STRIKES}")

                    # Block if threshold reached
                    if strike_tracker[caller] >= MAX_STRIKES:
                        block_number(caller)
            else:
                last_checked_call = None

            # Check for emergency SMS responses
            sms_list = read_recent_sms()
            for sms in sms_list:
                if EMERGENCY_KEYWORD.upper() in sms.get('body', '').upper():
                    print(f"EMERGENCY text received!")
                    max_ringer()
                    break

        time.sleep(2)  # Poll every 2 seconds

if __name__ == '__main__':
    main()
```

### Running the Script

```bash
python call_filter.py
```

> **Common Misconception:** Termux:API gives command-line access to Android hardware. The `termux-telephony-callinfo` command reads current call state; `termux-sms-send` sends texts; `termux-volume` controls ringer. No root access required.

> **Limitation:** Termux scripts may be killed by Samsung's aggressive battery management. See Samsung section below for configuration.

---

## Path D: Native Kotlin (Free, Code)

### Setup

1. Download **Android Studio** (free).
2. Create new project → **Empty Activity** → Kotlin.
3. Minimum SDK: **API 26 (Android 8.0)**.

### AndroidManifest.xml — Required Permissions

```xml
<uses-permission android:name="android.permission.READ_PHONE_STATE" />
<uses-permission android:name="android.permission.RECEIVE_SMS" />
<uses-permission android:name="android.permission.SEND_SMS" />
<uses-permission android:name="android.permission.MODIFY_AUDIO_SETTINGS" />
<uses-permission android:name="android.permission.FOREGROUND_SERVICE" />

<!-- Register receivers -->
<application>
    <receiver android:name=".CallReceiver" android:exported="true">
        <intent-filter>
            <action android:name="android.intent.action.PHONE_STATE" />
        </intent-filter>
    </receiver>
    <receiver android:name=".SmsReceiver" android:exported="true">
        <intent-filter>
            <action android:name="android.provider.Telephony.SMS_RECEIVED" />
        </intent-filter>
    </receiver>
</application>
```

### CallReceiver.kt — Core Logic Skeleton

```kotlin
class CallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == TelephonyManager.ACTION_PHONE_STATE_CHANGED) {
            val state = intent.getStringExtra(TelephonyManager.EXTRA_STATE)
            if (state == TelephonyManager.EXTRA_STATE_RINGING) {
                val incomingNumber = intent.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER)

                // 1. Check if within sleep hours (Time-based conditional)
                // 2. Mute ringer:
                val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
                audioManager.ringerMode = AudioManager.RINGER_MODE_SILENT

                // 3. Send auto-SMS via SmsManager
                // 4. Increment strikes in SharedPreferences
                // 5. If strikes >= 3, add to block list
            }
        }
    }
}
```

> **TODO:** Full Kotlin implementation (SmsManager integration, SharedPreferences strike tracker, time window check, block list integration).

---

## Samsung-Specific Configurations

### Battery Optimization (Critical)

Samsung One UI aggressively kills background processes. Configure these settings:

| Setting | Path | Action |
|---------|------|--------|
| Never Sleeping Apps | Settings → Device Care → Battery → Background Usage Limits → Never Sleeping Apps | Add Tasker/Termux/MacroDroid |
| Battery Unrestricted | Settings → Apps → [App Name] → Battery | Select **Unrestricted** |
| Do Not Disturb Bypass | Settings → Notifications → Do Not Disturb → App Notifications | Add app → Allow bypass |

### Samsung Call Blocking Workaround

Samsung blocks third-party apps from modifying the system block list directly. Workaround:

1. Create a contact group named **"AutoBlocked"** in Samsung Contacts.
2. Route repeat offenders' calls to **Voicemail** via call diversion instead of native blocking.
3. Alternative: Log blocked numbers to a file for manual review.

---

## Logic Flow Diagram

```
                    ┌─────────────────────────┐
                    │  INCOMING CALL DETECTED  │
                    └─────────────┬───────────┘
                                  │
                    ┌─────────────▼───────────┐
                    │   Within sleep hours?    │
                    └──────┬──────────┬───────┘
                           │ NO       │ YES
                           ▼          ▼
                     ┌────────┐  ┌─────────────┐
                     │ Ignore │  │ MUTE RINGER │
                     └────────┘  └──────┬──────┘
                                        │
                              ┌─────────▼─────────┐
                              │ Send auto-SMS     │
                              │ w/ EMERGENCY      │
                              └────────┬──────────┘
                                       │
                         ┌─────────────▼────────────┐
                         │ Wait for EMERGENCY reply  │
                         └──┬────────────────────┬──┘
                            │                    │
                    ┌───────▼──────┐    ┌────────▼────────┐
                    │ REPLY:       │    │ NO REPLY        │
                    │ "EMERGENCY"  │    │ (within 2 min)  │
                    └───────┬──────┘    └────────┬────────┘
                            │                    │
                    ┌───────▼──────┐    ┌────────▼────────┐
                    │ UNMUTE +    │    │ Call → Voicemail│
                    │ ALARM       │    │ +1 Strike to #  │
                    └──────────────┘    └────────┬────────┘
                                                 │
                                      ┌──────────▼──────────┐
                                      │ Strikes ≥ 3?        │
                                      └──────┬─────────┬────┘
                                             │ YES     │ NO
                                      ┌──────▼───┐ ┌──▼─────┐
                                      │ BLOCK    │ │ Do     │
                                      │ NUMBER   │ │ Nothing│
                                      └──────────┘ └────────┘
```

---

## Permission Requirements

| Permission | Purpose | Required On |
|------------|---------|-------------|
| `READ_PHONE_STATE` | Detect incoming calls & caller ID | All paths |
| `RECEIVE_SMS` | Read incoming texts for EMERGENCY keyword | All paths |
| `SEND_SMS` | Send auto-reply message to callers | All paths |
| `MODIFY_AUDIO_SETTINGS` | Mute/unmute ringer | All paths |
| `FOREGROUND_SERVICE` | Keep background service alive | Kotlin path |
| Do Not Disturb Bypass | Override system DND for emergency alarm | Samsung-specific |

---

## Quick Path Comparison

| Factor | Tasker | MacroDroid | Termux+Python | Kotlin |
|--------|--------|------------|---------------|--------|
| Cost | ₹300 | Free | Free | Free |
| Coding | None | None | Python | Kotlin |
| Setup Time | 30–45 min | 20–30 min | 45–60 min | Several hours |
| Battery Impact | Low (native) | Low (native) | Medium (polling loop) | Low (event-driven) |
| Reliability | High | Medium (7 macro limit) | Medium (may be killed) | High (foreground service) |
| Samsung Compatibility | Requires config | Requires config | Requires config + may be killed | Best |

---

## Remaining Gaps `[TODO]`

- [ ] Full Kotlin implementation — SmsManager, SharedPreferences, time-based condition, block list integration.
- [ ] Test Termux Python script on Samsung One UI 6+ — verify `termux-api` call detection reliability.
- [ ] Investigate Samsung's "Call Divert to Voicemail" API availability for non-system apps.
- [ ] Test MacroDroid's 7-macro limit — can the full logic fit within free tier?
- [ ] Battery consumption benchmark — Termux polling loop vs. Tasker event-driven.
- [ ] iOS alternative? (Apple restricts call/SMS automation — likely requires jailbreak or limited Shortcuts workaround).