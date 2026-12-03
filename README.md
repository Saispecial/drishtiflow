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

Enter the name the app should use on first launch. **Settings** lets you edit your name, optional age and gender, and the accent color. Settings also displays the device clock and opens the Android calendar and date/time screens. The profile stays on the device and the app adds the name to replies locally.

The app no longer saves question transcripts, recordings, or camera frames. Opening this version deletes the previous release's local question database. Online requests still use the active question, a camera frame, the device clock, and up to four recent turns held in memory.

Ask about local weather or tap **Local weather** while the camera is open. The app requests approximate location for the forecast and sends rounded coordinates only with weather requests. The backend supplies [Open-Meteo](https://open-meteo.com/) conditions and forecasts to Gemini, which can also describe what is visible in the sky. The free Open-Meteo API is intended for non-commercial use.

## Browser app

Open [DrishtiFlow on the web](https://drishtiflow-backend.vercel.app/). Camera and microphone access require HTTPS and browser permission. **Speak** records a short clip and sends it to Gemini for transcription. Browser voice playback uses the speech voices available on the device. Typed questions are available if a microphone is unavailable.

For offline camera text reading, open **Settings** and choose **Prepare offline reading** while online. The browser caches the app and Tesseract models for Latin, Hindi, and Marathi text. The browser profile and theme are local to that browser. Questions, voice clips, and camera frames are not saved in browser storage.

Run `npm ci` and `npm run build` in `backend` to prepare the self-hosted OCR assets. Vercel runs the same build when deploying the web app and API.

### Run locally with Docker Compose

Install [Docker with the Compose plugin](https://docs.docker.com/compose/install/) (included with Docker Desktop), then run this from the repository root:

```sh
docker compose up --build
```

Open [http://localhost:3000](http://localhost:3000). The first build downloads the Node image and OCR packages. The app opens without secrets. Settings, camera preview, and on-device text reading remain available. Online questions, transcription, and weather require a Gemini key and show a configuration message without one.

To enable online features for a local run, set `GEMINI_API_KEY` in your shell before starting Compose. The key is optional and is passed to the running container only. Use `docker compose down` to stop the app. This setup serves the web app locally and is separate from the Android and Vercel builds.
