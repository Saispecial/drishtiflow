import { recordVoice } from "./voice.js";
import { OCR_CACHE, OCR_FILES } from "./ocr-assets.js";

const $ = id => document.getElementById(id);
const video = $("preview");
const controls = ["speak", "describe", "offline", "weather", "repeat", "question", "ask"];
const defaults = { name: "", age: "", gender: "", theme: "green", language: "auto" };
let profile = { ...defaults };
try {
  profile = { ...defaults, ...JSON.parse(localStorage.getItem("drishtiflow.profile") || "{}") };
} catch {
  // The camera and analysis also work when browser storage is unavailable.
}
let stream;
let facing = "environment";
let cameraGeneration = 0;
let connecting = false;
let current;
let stopVoice;
let history = [];
let lastTurn = 0;
let lastAnswer;
let retryQuestion = "";
let ocrWorker;
let ocrLanguage;
let ocrScript;
let clockTimer;
const weatherWords = /\b(weather|forecast|rain|raining|rainfall|mausam|barish|varsham|mazhai|vaanilai|hawaamaan|varsad|vathavaranam)\b|मौसम|बारिश|हवामान|पाऊस|వాతావరణ|వర్ష|வானிலை|மழை|હવામાન|વરસાદ|ਮੌਸਮ|ਮੀਂਹ|കാലാവസ്ഥ|മഴ|\b(?:outside|outdoor|local) temperature\b|\btemperature (?:outside|today|here)\b/iu;

function saveProfile() {
  try {
    localStorage.setItem("drishtiflow.profile", JSON.stringify(profile));
    return true;
  } catch {
    return false;
  }
}

function applyProfile() {
  document.documentElement.dataset.theme = profile.theme;
  $("language").value = profile.language;
  $("welcome").textContent = profile.name
    ? "Ready, " + profile.name + "? Read a label, identify an object, or ask about the sky."
    : "Read a label, identify an object, or ask about the sky. DrishtiFlow speaks the answer aloud.";
}

function status(message) {
  $("status").textContent = message;
}

function refreshControls() {
  const active = Boolean(stream);
  $("cameraOpen").hidden = active;
  $("cameraOpen").disabled = connecting;
  $("cameraOpen").textContent = connecting ? "Opening camera…" : "Open camera";
  $("cameraClose").hidden = !active;
  $("cameraSwitch").hidden = !active;
  $("cameraSwitch").disabled = connecting || Boolean(current);
  video.hidden = !active;
  $("cameraPlaceholder").hidden = active;
  $("cameraState").textContent = active ? "Camera on" : "Camera off";
  $("cameraDot").classList.toggle("live", active);
  $("connection").textContent = navigator.onLine ? "Online" : "Offline";
  $("connection").parentElement.classList.toggle("online", navigator.onLine);
  for (const id of controls) $(id).disabled = !active || Boolean(current);
  $("speak").disabled = !active || (!stopVoice && (Boolean(current) || !navigator.onLine));
  $("speak").textContent = stopVoice ? "Finish speaking" : "Speak";
  $("repeat").disabled = !active || Boolean(current) || !lastAnswer;
  $("describe").textContent = retryQuestion ? "Try again" : "Describe";
  $("language").disabled = Boolean(current);
}

function stopCamera(reset = true) {
  cameraGeneration++;
  current?.abort();
  current = null;
  stopVoice = null;
  window.speechSynthesis?.cancel();
  stream?.getTracks().forEach(track => track.stop());
  stream = undefined;
  video.srcObject = null;
  connecting = false;
  if (reset) {
    lastAnswer = null;
    history = [];
    retryQuestion = "";
    $("answer").textContent = "Open the camera to ask about what’s in front of you.";
    $("source").hidden = true;
    status("Camera closed");
  }
  refreshControls();
}

async function openCamera() {
  if (connecting) return;
  if (!navigator.mediaDevices?.getUserMedia) {
    status("Camera access needs a supported browser on HTTPS.");
    return;
  }
  const generation = ++cameraGeneration;
  connecting = true;
  refreshControls();
  try {
    const acquired = await navigator.mediaDevices.getUserMedia({
      video: { facingMode: { ideal: facing }, width: { ideal: 1280 }, height: { ideal: 960 } },
      audio: false
    });
    if (generation !== cameraGeneration) {
      acquired.getTracks().forEach(track => track.stop());
      return;
    }
    stream = acquired;
    video.srcObject = stream;
    refreshControls();
    await video.play();
    if (generation !== cameraGeneration) return;
    for (const track of stream.getVideoTracks()) track.addEventListener("ended", () => {
      if (generation === cameraGeneration) {
        stopCamera();
        status("Camera access ended. Reopen it to continue.");
      }
    });
    status("Point the camera and ask a question");
    $("answer").textContent = navigator.onLine ? "You can speak, type, or ask me to describe the frame."
      : "You’re offline. Point at text and choose Read text offline.";
    (navigator.onLine ? $("speak") : $("offline")).focus();
  } catch (error) {
    if (generation !== cameraGeneration) return;
    stopCamera();
    status(error.name === "NotAllowedError" ? "Camera permission is off. Allow it in your browser and try again."
      : "The camera is unavailable. Check your device and try again.");
  } finally {
    if (generation === cameraGeneration) {
      connecting = false;
      refreshControls();
    }
  }
}

function cameraFrame(online) {
  if (!stream || !video.videoWidth || video.readyState < HTMLMediaElement.HAVE_CURRENT_DATA) {
    throw new Error("The camera is still getting ready. Try again shortly.");
  }
  const canvas = document.createElement("canvas");
  const scale = Math.min(1, (online ? 1280 : 1600) / Math.max(video.videoWidth, video.videoHeight));
  canvas.width = Math.max(1, Math.round(video.videoWidth * scale));
  canvas.height = Math.max(1, Math.round(video.videoHeight * scale));
  canvas.getContext("2d").drawImage(video, 0, 0, canvas.width, canvas.height);
  if (!online) return canvas;
  for (const quality of [.88, .76, .64, .52]) {
    const data = canvas.toDataURL("image/jpeg", quality).split(",")[1];
    if (data && data.length <= 512000) return data;
  }
  throw new Error("Couldn't prepare that frame. Point steadily and try again.");
}

function languageTag() {
  return $("language").value || "auto";
}

function personalized(text) {
  return profile.name ? profile.name + ", " + text : text;
}

function playAnswer(text, tag) {
  if (!window.speechSynthesis) return;
  speechSynthesis.cancel();
  const utterance = new SpeechSynthesisUtterance(personalized(text));
  utterance.lang = tag === "auto" ? navigator.language : tag;
  const voices = speechSynthesis.getVoices();
  const base = utterance.lang.split("-")[0];
  const matches = voices.filter(voice => voice.lang.split("-")[0] === base);
  const voice = matches.find(candidate => candidate.lang === utterance.lang && (navigator.onLine || candidate.localService))
    || matches.find(candidate => navigator.onLine || candidate.localService);
  if (voice) utterance.voice = voice;
  speechSynthesis.speak(utterance);
}

function explain(text, tag, label, weather = false) {
  lastAnswer = { text, tag };
  status(label);
  $("answer").textContent = personalized(text);
  $("source").hidden = !weather;
  playAnswer(text, tag);
}

function localTime(date = new Date()) {
  const pad = value => String(value).padStart(2, "0");
  const offset = -date.getTimezoneOffset();
  const zone = (offset >= 0 ? "+" : "-") + pad(Math.floor(Math.abs(offset) / 60)) + ":" + pad(Math.abs(offset) % 60);
  return date.getFullYear() + "-" + pad(date.getMonth() + 1) + "-" + pad(date.getDate())
    + "T" + pad(date.getHours()) + ":" + pad(date.getMinutes()) + ":" + pad(date.getSeconds()) + zone;
}

async function callApi(payload, operation) {
  const response = await fetch("/api/analyze", {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(payload),
    signal: operation.signal,
    cache: "no-store"
  });
  if (response.status === 429) throw new Error("Too many requests. Try again in a minute.");
  const data = await response.json().catch(() => ({}));
  if (!response.ok) throw new Error(data.error || "Online analysis is temporarily unavailable.");
  return data;
}

function findLocation(operation) {
  return new Promise((resolve, reject) => {
    if (!navigator.geolocation) {
      reject(new Error("This browser cannot provide your location."));
      return;
    }
    const signal = operation.signal;
    const onAbort = () => reject(signal.reason);
    signal.addEventListener("abort", onAbort, { once: true });
    const finish = callback => value => {
      signal.removeEventListener("abort", onAbort);
      if (!signal.aborted) callback(value);
    };
    navigator.geolocation.getCurrentPosition(finish(({ coords }) => resolve({
      latitude: Math.round(coords.latitude * 100) / 100,
      longitude: Math.round(coords.longitude * 100) / 100
    })), finish(error => reject(new Error(error.code === 1
      ? "Allow location access in your browser to get your local forecast."
      : "Your location is unavailable. Turn on location services and try again."))),
    { enableHighAccuracy: false, maximumAge: 600000, timeout: 8500 });
  });
}

async function ask(question, operation, forceWeather = false) {
  if (!navigator.onLine) throw new Error("You’re offline. Choose Read text offline for text in the camera.");
  const tag = languageTag();
  const weather = forceWeather || weatherWords.test(question);
  let weatherLocation;
  if (weather) {
    status("Getting the local forecast…");
    weatherLocation = await findLocation(operation);
  }
  status("Looking at the camera frame…");
  if (Date.now() - lastTurn > 60000) history = [];
  const payload = {
    image: cameraFrame(true), mimeType: "image/jpeg", question, language: tag, history,
    device_time: localTime(), timezone: Intl.DateTimeFormat().resolvedOptions().timeZone
  };
  if (weatherLocation) payload.weather_location = weatherLocation;
  const data = await callApi(payload, operation);
  operation.signal.throwIfAborted();
  if (!data.spoken_response) throw new Error("The assistant didn't return an answer. Try again.");
  history = [...history, { q: question, a: data.spoken_response }].slice(-4);
  lastTurn = Date.now();
  retryQuestion = data.status === "re_aim_needed" ? question : "";
  explain(data.spoken_response, tag, retryQuestion ? "Reposition the camera" :
    data.weather_source ? "Local weather" : "Answer", Boolean(data.weather_source));
}

function recordTask(label, action) {
  if (!stream || current) return;
  const operation = new AbortController();
  current = operation;
  $("source").hidden = true;
  window.speechSynthesis?.cancel();
  status(label);
  refreshControls();
  action(operation).catch(error => {
    if (current === operation) {
      const message = error.name === "NotAllowedError" ? "Allow microphone access to use Speak, or type your question."
        : error instanceof TypeError ? "Couldn't reach the service. Check your connection and try again."
          : error.message || "Something went wrong. Try again.";
      explain(message, "en-IN", "Try again");
    }
  }).finally(() => {
    if (current !== operation) return;
    current = null;
    stopVoice = null;
    refreshControls();
  });
}

async function askByVoice(operation) {
  const audio = await recordVoice(operation.signal, stop => {
    if (current !== operation) return;
    stopVoice = stop;
    status("Listening… tap Finish speaking when you’re done.");
    refreshControls();
  });
  stopVoice = null;
  refreshControls();
  status("Transcribing your question…");
  const data = await callApi({ mode: "transcribe", audio, language: languageTag() }, operation);
  if (!data.transcript) throw new Error("I didn't hear a question. Try again or type it.");
  return ask(data.transcript, operation);
}

function loadOcrScript() {
  if (!ocrScript) ocrScript = new Promise((resolve, reject) => {
    const script = document.createElement("script");
    script.src = "/ocr/tesseract.min.js";
    script.onload = resolve;
    script.onerror = () => {
      script.remove();
      ocrScript = null;
      reject(new Error("Offline reading isn't prepared yet. Download it from Settings while online."));
    };
    document.head.append(script);
  });
  return ocrScript;
}

async function readOffline(operation) {
  const frame = cameraFrame(false);
  const tag = languageTag();
  const model = { "hi-IN": "hin", "mr-IN": "mar" }[tag] || "eng";
  await loadOcrScript();
  if (ocrWorker && ocrLanguage !== model) {
    await ocrWorker.terminate();
    ocrWorker = null;
  }
  if (!ocrWorker) {
    const root = location.origin + "/ocr/";
    try {
      ocrWorker = await window.Tesseract.createWorker(model, 1, {
        langPath: root,
        workerPath: root + "worker.min.js",
        corePath: root + "tesseract-core-lstm.wasm.js"
      });
      ocrLanguage = model;
    } catch {
      throw new Error("The reading model couldn't load. Open Settings and prepare offline reading while online.");
    }
  }
  operation.signal.throwIfAborted();
  const { data } = await ocrWorker.recognize(frame);
  operation.signal.throwIfAborted();
  const text = data.text.trim();
  explain(text || "I couldn't read any text. Move closer and hold the camera steady.",
    text ? tag : "en-IN", "Read on this device");
}

function updateClock() {
  $("clock").textContent = new Intl.DateTimeFormat(undefined, {
    dateStyle: "full", timeStyle: "short"
  }).format(new Date());
}

async function updateOfflineStatus() {
  if (!window.caches) return;
  try {
    const cache = await caches.open(OCR_CACHE);
    const entries = await Promise.all(OCR_FILES.map(path => cache.match(path)));
    if (entries.every(Boolean)) $("offlineStatus").textContent = "Offline reading is ready in this browser.";
  } catch {
    // Cache access varies by browser storage policy.
  }
}

async function prepareOffline() {
  $("prepareOffline").disabled = true;
  $("offlineStatus").textContent = "Downloading reading models…";
  try {
    if (!navigator.serviceWorker || !window.caches) throw new Error();
    await navigator.serviceWorker.register("/sw.js", { type: "module" });
    await navigator.serviceWorker.ready;
    const cache = await caches.open(OCR_CACHE);
    await cache.addAll(OCR_FILES);
    $("offlineStatus").textContent = "Offline reading is ready in this browser.";
  } catch {
    $("offlineStatus").textContent = "Couldn't prepare offline reading. Check the connection and browser storage settings.";
  } finally {
    $("prepareOffline").disabled = false;
  }
}

$("cameraOpen").addEventListener("click", openCamera);
$("cameraClose").addEventListener("click", () => { stopCamera(); $("cameraOpen").focus(); });
$("cameraSwitch").addEventListener("click", () => {
  stopCamera(false);
  facing = facing === "environment" ? "user" : "environment";
  openCamera();
});
$("language").addEventListener("change", () => { profile.language = languageTag(); saveProfile(); });
$("describe").addEventListener("click", () => recordTask("Preparing the camera…", operation => ask(
  retryQuestion || "Describe what is visible in front of the camera.", operation)));
$("weather").addEventListener("click", () => recordTask("Preparing the local forecast…", operation => ask(
  "What is the local weather today? Tell me what you can see in the sky.", operation, true)));
$("offline").addEventListener("click", () => recordTask("Reading text on this device…", readOffline));
$("repeat").addEventListener("click", () => { if (lastAnswer) playAnswer(lastAnswer.text, lastAnswer.tag); });
$("speak").addEventListener("click", () => {
  if (stopVoice) {
    const stop = stopVoice;
    stopVoice = null;
    refreshControls();
    stop();
  } else {
    recordTask("Starting the microphone…", askByVoice);
  }
});
$("questionForm").addEventListener("submit", event => {
  event.preventDefault();
  const question = $("question").value.trim();
  if (question) recordTask("Preparing the camera…", operation => ask(question, operation));
});

const settingsDialog = $("settingsDialog");
$("settingsOpen").addEventListener("click", () => {
  for (const key of ["name", "age", "gender", "theme"]) $(key).value = profile[key];
  $("calendar").value = localTime().slice(0, 10);
  updateClock();
  clockTimer = setInterval(updateClock, 1000);
  updateOfflineStatus();
  settingsDialog.showModal();
});
settingsDialog.addEventListener("close", () => clearInterval(clockTimer));
$("settingsCancel").addEventListener("click", () => settingsDialog.close());
$("settingsForm").addEventListener("submit", event => {
  event.preventDefault();
  for (const key of ["name", "age", "gender", "theme"]) profile[key] = $(key).value.trim();
  const saved = saveProfile();
  applyProfile();
  settingsDialog.close();
  status(saved ? "Settings saved on this device" : "Settings apply until you close this tab. Browser storage is unavailable.");
});
$("prepareOffline").addEventListener("click", prepareOffline);
window.addEventListener("keydown", event => {
  if (event.code === "Space" && !event.repeat && !settingsDialog.open && !$("speak").disabled &&
      !event.target.closest("button, input, select, textarea, a, [contenteditable]")) {
    event.preventDefault();
    $("speak").click();
  }
});
for (const name of ["online", "offline"]) window.addEventListener(name, refreshControls);
window.addEventListener("pagehide", () => stopCamera());
if (navigator.serviceWorker) navigator.serviceWorker.register("/sw.js", { type: "module" }).catch(() => {});
applyProfile();
refreshControls();
