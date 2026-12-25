# -*- coding: utf-8 -*-
"""
ClassFit Local Deterministic Embedding Stub (stdlib only, zero external dependencies).
Provides /v1/embeddings and /health on 0.0.0.0:38089 for offline Docker demo & RAG indexing.
"""
import datetime
import hashlib
import http.server
import json
import math
import os

HOST = os.environ.get("CLASSFIT_EMBED_STUB_HOST", "0.0.0.0")
PORT = int(os.environ.get("CLASSFIT_EMBED_STUB_PORT", "38089"))


def log_line(msg):
    ts = datetime.datetime.now().strftime("%Y-%m-%d %H:%M:%S")
    print(f"[{ts}] {msg}", flush=True)


def text_to_vec(text, dim=64):
    vec = [0.0] * dim
    s = str(text or "")
    tokens = (
        list(s)
        + [s[i : i + 2] for i in range(max(0, len(s) - 1))]
        + [s[i : i + 3] for i in range(max(0, len(s) - 2))]
    )
    for tok in tokens:
        h = int(hashlib.md5(tok.encode("utf-8")).hexdigest()[:8], 16)
        idx = h % dim
        sign = 1.0 if ((h >> 8) & 1) == 0 else -1.0
        vec[idx] += sign
    norm = math.sqrt(sum(v * v for v in vec)) or 1.0
    return [round(v / norm, 6) for v in vec]


class EmbedHandler(http.server.BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"

    def _read_body(self):
        te = (self.headers.get("Transfer-Encoding") or "").lower()
        if "chunked" in te:
            chunks = []
            while True:
                sz_line = self.rfile.readline().strip()
                if not sz_line:
                    continue
                sz = int(sz_line.split(b";")[0], 16)
                if sz == 0:
                    self.rfile.readline()
                    break
                chunks.append(self.rfile.read(sz))
                self.rfile.readline()
            return b"".join(chunks)
        length = int(self.headers.get("Content-Length", "0"))
        return self.rfile.read(length) if length > 0 else b""

    def _send_json(self, code, payload):
        resp = json.dumps(payload, ensure_ascii=False).encode("utf-8")
        self.send_response(code)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(resp)))
        self.send_header("Connection", "close")
        self.end_headers()
        self.wfile.write(resp)

    def do_GET(self):
        if self.path.startswith("/health"):
            self._send_json(200, {"status": "ok", "service": "classfit-embedding-stub", "port": PORT, "dim": 64})
        else:
            self._send_json(404, {"error": "not found"})

    def do_POST(self):
        if not self.path.startswith("/v1/embeddings"):
            self._send_json(404, {"error": "not found"})
            return
        try:
            raw = self._read_body().decode("utf-8")
            body = json.loads(raw)
            inputs = body.get("input", [])
            if isinstance(inputs, str):
                inputs = [inputs]
            model = body.get("model", "bge-m3")
            data = [{"object": "embedding", "index": i, "embedding": text_to_vec(t)} for i, t in enumerate(inputs)]
            log_line(f"POST {self.path} model={model} inputs={len(inputs)} -> 200")
            self._send_json(200, {"object": "list", "data": data, "model": model})
        except Exception as ex:
            log_line(f"POST {self.path} ERROR: {ex}")
            self._send_json(400, {"error": str(ex)})

    def log_message(self, fmt, *args):
        pass


class ReusableThreadingHTTPServer(http.server.ThreadingHTTPServer):
    allow_reuse_address = True


def main():
    srv = ReusableThreadingHTTPServer((HOST, PORT), EmbedHandler)
    log_line(f"Embedding Stub listening on http://{HOST}:{PORT}/v1/embeddings")
    try:
        srv.serve_forever()
    except KeyboardInterrupt:
        pass
    finally:
        srv.server_close()


if __name__ == "__main__":
    main()
