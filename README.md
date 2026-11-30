# DrishtiFlow

Android visual-assistance prototype with a live camera preview, typed questions, and spoken answers. The included demo scenarios work independently of the Gemini backend.

## Vercel backend

Import the repository into Vercel with `backend` as its root directory. Set these Production environment variables and deploy.

| Variable | Value |
| --- | --- |
| `GEMINI_API_KEY` | An API key from [Google AI Studio](https://aistudio.google.com/apikey). |
| `DRISHTIFLOW_ACCESS_CODE` | A random access code for the project owner and pilot users. Generate one with `node -p "require('node:crypto').randomBytes(24).toString('hex')"`. |
| `GEMINI_MODEL` | Optional model override. Defaults to Gemini 3.5 Flash-Lite. |

The app sends the current image, typed question, language, and up to four previous turns to `POST /api/analyze`. The endpoint checks the pilot code before calling Gemini. Provider credentials belong in Vercel.

## Android build and connection

Use JDK 17, Android SDK 35, and Gradle 8.9 to build `:app:assembleDebug` from the repository root. Configure the SDK location in your local `local.properties`. Gradle packages the root `index.html` into the WebView assets.

Install the newly built APK from `app/build/outputs/apk/debug/`. The app defaults to the [DrishtiFlow production backend](https://drishtiflow-backend.vercel.app). In **Demo & Evidence**, enter the pilot access code and change the backend URL if you are using another deployment. Enable **Live Camera**, point at an object or label, and type a question. The Android TTS engine reads the result using its installed voices.

The source currently supports typed input and single-frame analysis. Microphone transcription, automatic follow-up listening, and on-device OCR are open features. The airplane-mode demo uses preset text.
