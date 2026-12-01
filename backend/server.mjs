import { createReadStream } from "node:fs";
import { stat } from "node:fs/promises";
import { createServer } from "node:http";
import { extname, resolve, sep } from "node:path";
import { pipeline } from "node:stream/promises";
import { fileURLToPath } from "node:url";
import analyze from "./api/analyze.mjs";

const publicRoot = fileURLToPath(new URL("./public", import.meta.url));
const maxRequestBytes = 530_000;
const contentTypes = {
  ".html": "text/html; charset=utf-8",
  ".css": "text/css; charset=utf-8",
  ".js": "text/javascript; charset=utf-8",
  ".wasm": "application/wasm",
  ".gz": "application/gzip"
};
const securityHeaders = {
  "X-Content-Type-Options": "nosniff",
  "Referrer-Policy": "no-referrer",
  "Permissions-Policy": "camera=(self), microphone=(self), geolocation=(self)"
};

function requestTooLarge(request, response) {
  request.resume();
  response.writeHead(413, { "Content-Type": "application/json", "Cache-Control": "no-store" });
  response.end(JSON.stringify({ error: "The request is too large." }));
}

async function serveAnalysis(request, response, url) {
  const hasBody = !["GET", "HEAD"].includes(request.method);
  let body;
  if (hasBody) {
    if (Number(request.headers["content-length"]) > maxRequestBytes) {
      requestTooLarge(request, response);
      return;
    }
    const chunks = [];
    let size = 0;
    for await (const chunk of request.iterator({ destroyOnReturn: false })) {
      size += chunk.length;
      if (size > maxRequestBytes) {
        requestTooLarge(request, response);
        return;
      }
      chunks.push(chunk);
    }
    body = Buffer.concat(chunks, size);
  }
  const result = await analyze.fetch(new Request(url, {
    method: request.method,
    headers: request.headers,
    body
  }));
  response.writeHead(result.status, Object.fromEntries(result.headers));
  response.end(request.method === "HEAD" ? undefined : Buffer.from(await result.arrayBuffer()));
}

async function serveStatic(request, response, pathname) {
  if (request.method !== "GET" && request.method !== "HEAD") {
    response.writeHead(405, { Allow: "GET, HEAD" }).end();
    return;
  }
  const decoded = decodeURIComponent(pathname);
  const file = resolve(publicRoot, "." + (decoded === "/" ? "/index.html" : decoded));
  const info = file.startsWith(publicRoot + sep) ? await stat(file).catch(() => null) : null;
  if (!info?.isFile()) {
    response.writeHead(404, { "Content-Type": "text/plain; charset=utf-8" }).end("Not found.");
    return;
  }
  response.writeHead(200, {
    "Content-Type": contentTypes[extname(file)] ?? "application/octet-stream",
    "Content-Length": info.size,
    "Cache-Control": "no-cache"
  });
  if (request.method === "HEAD") response.end();
  else await pipeline(createReadStream(file), response);
}

createServer(async (request, response) => {
  for (const [key, value] of Object.entries(securityHeaders)) response.setHeader(key, value);
  try {
    const url = new URL(request.url, "http://" + request.headers.host);
    if (url.pathname === "/api/analyze") await serveAnalysis(request, response, url);
    else await serveStatic(request, response, url.pathname);
  } catch (error) {
    if (response.headersSent) {
      response.destroy();
      return;
    }
    const badUrl = error instanceof URIError || error.code === "ERR_INVALID_URL";
    response.writeHead(badUrl ? 400 : 500, { "Content-Type": "text/plain; charset=utf-8" });
    response.end(badUrl ? "Invalid URL." : "An application error occurred.");
  }
}).listen(3000, "0.0.0.0", () => console.log("DrishtiFlow listening on port 3000"));
