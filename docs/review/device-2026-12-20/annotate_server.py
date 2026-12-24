#!/usr/bin/env python3
"""Tiny localhost server for the Relay UI review annotator.

Serves this folder and stores the comment state in feedback.json next to this file.
Loopback only; no external network. Body is a JSON document with a bounded comment list.
"""
import json
import os
import sys
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path

ROOT = Path(__file__).resolve().parent
FEEDBACK = ROOT / "feedback.json"
PORT = int(os.environ.get("RELAY_REVIEW_PORT", "8791"))
MAX_BODY = 4_000_000
MAX_COMMENTS = 3000


class Handler(SimpleHTTPRequestHandler):
    def __init__(self, *args, **kwargs):
        super().__init__(*args, directory=str(ROOT), **kwargs)

    def log_message(self, fmt, *args):
        print("annotator:", fmt % args, flush=True)

    def _common_headers(self):
        self.send_header("Cache-Control", "no-store")
        self.send_header("Access-Control-Allow-Origin", "*")
        self.send_header("Access-Control-Allow-Methods", "GET, POST, OPTIONS")
        self.send_header("Access-Control-Allow-Headers", "Content-Type")

    def _send_json(self, status, obj):
        body = json.dumps(obj).encode("utf-8")
        self.send_response(status)
        self._common_headers()
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def do_OPTIONS(self):
        self.send_response(204)
        self._common_headers()
        self.end_headers()

    def do_GET(self):
        if self.path.split("?", 1)[0] == "/api/feedback":
            try:
                data = json.loads(FEEDBACK.read_text("utf-8"))
                if not isinstance(data, dict) or not isinstance(data.get("comments"), list):
                    raise ValueError("bad feedback shape")
            except FileNotFoundError:
                data = {"version": 1, "comments": []}
            except Exception:
                data = {"version": 1, "comments": []}
            self._send_json(200, data)
            return
        super().do_GET()

    def do_POST(self):
        if self.path.split("?", 1)[0] != "/api/feedback":
            self._send_json(404, {"ok": False, "error": "not found"})
            return
        try:
            length = int(self.headers.get("Content-Length", "0"))
        except ValueError:
            length = -1
        if length < 0 or length > MAX_BODY:
            self._send_json(413, {"ok": False, "error": "body too large"})
            return
        try:
            payload = json.loads(self.rfile.read(length).decode("utf-8"))
            if not isinstance(payload, dict) or not isinstance(payload.get("comments"), list):
                raise ValueError("expected an object with a comments list")
            if len(payload["comments"]) > MAX_COMMENTS:
                raise ValueError("too many comments")
            # Store only the fields the annotator defines; never echo arbitrary inbound data back.
            cleaned = []
            for c in payload["comments"]:
                if not isinstance(c, dict):
                    continue
                text = c.get("text")
                shot = c.get("shot")
                if not isinstance(text, str) or not isinstance(shot, str) or not shot:
                    continue
                try:
                    fx = min(1.0, max(0.0, float(c.get("fx", 0.5))))
                    fy = min(1.0, max(0.0, float(c.get("fy", 0.5))))
                except (TypeError, ValueError):
                    fx = fy = 0.5
                cleaned.append(
                    {
                        "id": str(c.get("id", ""))[:80],
                        "shot": shot[:120],
                        "fx": fx,
                        "fy": fy,
                        "text": text[:4000],
                        "createdAt": int(c.get("createdAt", 0) or 0),
                    }
                )
            cleaned = cleaned[:MAX_COMMENTS]
            out = {"version": 1, "updatedAt": int(payload.get("updatedAt", 0) or 0), "comments": cleaned}
            tmp = FEEDBACK.with_suffix(".json.tmp")
            tmp.write_text(json.dumps(out, indent=1), "utf-8")
            os.replace(tmp, FEEDBACK)
            self._send_json(200, {"ok": True, "count": len(cleaned)})
        except Exception as exc:  # noqa: BLE001 - reply cleanly to the browser
            self._send_json(400, {"ok": False, "error": str(exc)[:200]})


def main():
    server = ThreadingHTTPServer(("127.0.0.1", PORT), Handler)
    print(f"Relay review annotator: http://127.0.0.1:{PORT}/annotate.html", flush=True)
    print(f"Feedback file: {FEEDBACK}", flush=True)
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        pass
    finally:
        server.server_close()


if __name__ == "__main__":
    main()
