# DrishtiFlow

Android visual-assistance prototype with a live camera preview, spoken questions, offline text reading, and spoken answers. Typed questions and preset demos remain available in Demo & Evidence.

## Vercel backend

Import the repository into Vercel with `backend` as its root directory. Set these Production environment variables and deploy.

| Variable | Value |
| --- | --- |
| `GEMINI_API_KEY` | An API key from a Free Tier [Google AI Studio project](https://aistudio.google.com/apikey). The project associated with the key determines billing. |
| `GEMINI_MODEL` | Optional model override. Defaults to [Gemini 4 Hydrogen](https://aistudio.google.com/docs/models/gemini-4-hydrogen). |

The app sends the current image, transcribed or typed question, language, and up to four previous turns to `POST /api/analyze`. The production Vercel Firewall limits analysis requests to 30 per minute per IP. If you deploy your own instance, configure a rate limit for that route before enabling Gemini. The Gemini key stays in Vercel.

## Android build and connection

Use JDK 17, Android SDK 35, and Gradle 8.9 to build `:app:assembleDebug` from the repository root. Configure the SDK location in your local `local.properties`. Gradle packages the root `index.html` into the WebView assets.

Install the newly built APK from `app/build/outputs/apk/debug/`. Enable **Live Camera**, point at an object or label, and tap **Speak** to ask a question. Android speech recognition and installed text-to-speech voices determine supported languages. Automatic follow-up listening and code-mixed speech recognition are outside the current implementation.

Without a network connection, or after choosing **Use Offline Reading**, tap **Read Text** to read the current frame with bundled ML Kit models. Choose Hindi or Marathi for Devanagari. Other profiles use the Latin model. Offline reading transcribes visible text, while online analysis answers questions about the scene.
