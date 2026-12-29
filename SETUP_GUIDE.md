# Setup Guide

## Requirements

- Android 8.0 (API 26) or newer.
- For voice input: a device with Android Speech Recognition service installed (for example Google app / Speech Services by Google) and a working microphone.
- For cloud AI answers and screenshot vision: an API key from OpenAI, Google AI Studio (Gemini), or Anthropic, plus internet connectivity.

## 1. Install Phone-Action.apk

1. Obtain `Phone-Action.apk` from the GitHub Actions `Phone-Action-apk` artifact of `debug-apk.yml` (or from `/storage/emulated/0/Download/Phone-Action.apk` if delivered there).
2. Open the file on the device (from Files or Download manager).
3. If Android blocks installation from this source, follow the prompt to allow **Install unknown apps** for that app (Files/browser), then return and confirm Install.
4. If you previously installed a build signed with a different key, Android will refuse to update it in place. Uninstall the old build first (this clears its app data), then install the new APK. Subsequent builds signed with the same key update in place.

The package name is `me.phone.action` in both debug and release builds.

## 2. Six-step Setup Wizard

On first launch, Phone Action opens the Setup Wizard. Progress is saved automatically after every step, so closing and reopening the app resumes where you left off.

### Step 1: Welcome
Read the capability summary, platform limits, and privacy notes. Tap **Start setup** (or Next).

### Step 2: AI provider
- Choose **Local** if you only want offline phone commands, app launching, volume/brightness, search, and routines without an API key.
- Choose **OpenAI**, **Gemini**, or **Anthropic**, paste your API key, and tap **Save**.
  - Keys are saved in Android EncryptedSharedPreferences on-device only.
  - Tap **Test connection** to verify the key and model against the real provider API.
  - You can tap **Continue without AI** and configure a provider later under AI Models.

### Step 3: Permissions
Review and grant the permissions you want:
- **Microphone** (`RECORD_AUDIO`): required for voice input. Tap the row button to trigger Android's runtime permission prompt.
- **Notifications** (`POST_NOTIFICATIONS` on Android 13+): needed for foreground service notifications (floating overlay and screen capture). Tap to request.
- **Display over other apps** (`SYSTEM_ALERT_WINDOW`): needed for the floating assistant bubble. Tapping opens the system Overlay settings page for Phone Action; enable the toggle there and press Back.
- **Accessibility** (`PhoneActionAccessibilityService`): optional; needed for global Back/Home and accessibility text reading. Tapping opens Accessibility settings; find Phone Action and enable it.
- **Modify system settings** (`WRITE_SETTINGS`): needed for brightness control. Tapping opens the system Write Settings page; enable permission and press Back.
- **Battery optimization exemption**: optional; helps keep foreground voice/overlay sessions alive on aggressive OEM battery managers.

All permissions except microphone are optional for basic commands, and features degrade gracefully with clear messages when a permission is missing.

### Step 4: Voice
- Choose recognition language (`en-US` or `ar-SA`).
- Tap **Test speech** to hear TTS output and verify speaker/audio routing.
- Tap **Start listening test** and say a phrase such as "Open WhatsApp" or "ارفع الصوت". The live transcript appears in the card. Tap Stop when finished.

### Step 5: Phone Control
- Optionally start the floating assistant overlay (if Overlay permission is granted).
- Check Accessibility and Write Settings status shortcuts.
- Keep **Confirm sensitive actions** enabled (recommended) so opening external URLs and preparing messages always asks before executing.

### Step 6: Review
Review per-step completion indicators, active AI provider, and recognition language. Tap **Finish and start** to mark setup complete and open Home. Incomplete optional steps can be finished later from the corresponding screens.

## 3. Everyday usage

- Tap the microphone button on Home or Voice to speak a command.
- Type a command in the Home or Actions input field and submit.
- Use **Automation** (More -> Automation) to create a routine such as:
  - Name: `Morning`
  - Trigger phrase: `good morning`
  - Commands (one per line):
    ```
    volume up
    open Wi-Fi settings
    search for daily news
    ```
  - Tap **Run** on the routine, or say/type `good morning` in the assistant.

## 4. Screen Assistant

- To analyze a screenshot with AI vision:
  1. Open the **Screen** tab.
  2. Ensure a cloud provider (OpenAI, Gemini, or Anthropic) with a valid API key is selected.
  3. Tap the screenshot capture button and accept Android's **Start recording or casting** consent dialog.
  4. Phone Action captures one frame in memory and sends it to the provider. No screenshot is saved to your gallery or disk.
- To read screen text locally without sending pixels to the cloud, enable Accessibility for Phone Action and use the screen-text action. Password fields are excluded.

## 5. Language and theme

Open **Settings** (or More -> Settings):
- **Language**: System default, English, or Arabic. Selecting Arabic switches both strings and layout direction to RTL.
- **Theme**: System, Light, or Dark.
