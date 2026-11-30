import { copyFile, mkdir } from "node:fs/promises";

const assets = {
  "tesseract.min.js": "tesseract.js/dist/tesseract.min.js",
  "worker.min.js": "tesseract.js/dist/worker.min.js",
  "tesseract-core-lstm.wasm.js": "tesseract.js-core/tesseract-core-lstm.wasm.js",
  "tesseract-core-lstm.wasm": "tesseract.js-core/tesseract-core-lstm.wasm",
  "TESSERACT-LICENSE": "tesseract.js/LICENSE.md",
  "TESSERACT-CORE-LICENSE": "tesseract.js-core/LICENSE"
};
for (const language of ["eng", "hin", "mar"]) {
  assets[language + ".traineddata.gz"] = "@tesseract.js-data/" + language + "/4.0.0_best_int/" + language + ".traineddata.gz";
}
const output = new URL("../public/ocr/", import.meta.url);
await mkdir(output, { recursive: true });
await Promise.all(Object.entries(assets).map(([name, source]) =>
  copyFile(new URL("../node_modules/" + source, import.meta.url), new URL(name, output))));
