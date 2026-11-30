export const OCR_CACHE = "drishtiflow-ocr-v1";
export const OCR_CORE = [
  "/ocr/tesseract.min.js",
  "/ocr/worker.min.js",
  "/ocr/tesseract-core-lstm.wasm.js",
  "/ocr/tesseract-core-lstm.wasm"
];
export const OCR_FILES = [...OCR_CORE, ...["eng", "hin", "mar"].map(language => "/ocr/" + language + ".traineddata.gz")];
