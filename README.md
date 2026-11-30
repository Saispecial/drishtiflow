# DrishtiFlow

Native Android visual-assistance app with a CameraX live preview, spoken or typed questions, offline text reading, and spoken answers.

## Vercel backend

Import the repository into Vercel with `backend` as its root directory. Set these Production environment variables and deploy.

| Variable | Value |
| --- | --- |
| `GEMINI_API_KEY` | An API key from a Free Tier [Google AI Studio project](https://aistudio.google.com/apikey). The project associated with the key determines billing. |
| `GEMINI_MODEL` | Optional model override. Defaults to [Gemini 4 Hydrogen](https://aistudio.google.com/docs/models/gemini-4-hydrogen). |

The app sends the current image, transcribed or typed question, language, and up to four previous turns to `POST /api/analyze`. The production Vercel Firewall limits analysis requests to 30 per minute per IP. If you deploy your own instance, configure a rate limit for that route before enabling Gemini. The Gemini key stays in Vercel.

## Android build and connection

Use JDK 17, Android SDK 35, and Gradle 8.9 to build `:app:assembleDebug` from the repository root. Configure the SDK location in your local `local.properties`. Gradle downloads CameraX and bundles the ML Kit text recognition models.

Install the newly built APK from `app/build/outputs/apk/debug/`. Tap **Open camera** on the welcome screen and allow camera access. Point at an object or label and tap **Speak**, **Type a question**, or **Describe**. The app takes a frame after the question and sends the oriented JPEG to the backend. Tap **Close camera** to return to the welcome screen. Android speech recognition and installed text-to-speech voices determine which languages work on the device. The picker includes English (India), Hindi, Telugu, Tamil, Gujarati, Marathi, Malayalam, and Punjabi.

Tap **Read Text Offline** to transcribe the current frame with bundled ML Kit models without contacting the backend. Choose Hindi or Marathi for Devanagari. Other profiles use the Latin model.

On first launch, enter the name the app should use. It stores the name on the device and adds it to displayed and spoken answers. Recognized speech and typed questions are saved as text in private app storage. They expire after seven days and are purged when the app runs or Android executes its scheduled cleanup. **Clear saved questions** deletes them sooner. The app does not save audio or camera frames on the device. Online requests still send the active question, a camera frame, and recent conversation context to Gemini.
