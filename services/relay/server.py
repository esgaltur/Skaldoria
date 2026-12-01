"""Same-origin relay and optional static SPA host; no third-party server dependencies."""
import argparse
from http import HTTPStatus
from http.cookies import SimpleCookie
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer
import json
import re
from urllib.parse import urlsplit

from portals import PORTAL
from session_store import RelayError, SessionStore

STORE = SessionStore()
ROUTE = re.compile(r"^/relay/([a-f0-9-]{36})/(host|state|event|remote|audience)/?$")


class RelayHandler(SimpleHTTPRequestHandler):
    extensions_map = {**SimpleHTTPRequestHandler.extensions_map, ".wasm": "application/wasm", ".mjs": "text/javascript"}

    def _reply(self, status, data, content_type="application/json", cookie=None):
        content = data.encode() if isinstance(data, str) else json.dumps(data, ensure_ascii=False).encode()
        self.send_response(status)
        self.send_header("Content-Type", content_type + "; charset=utf-8")
        self.send_header("Content-Length", str(len(content)))
        self.send_header("Cache-Control", "no-store")
        self.send_header("X-Content-Type-Options", "nosniff")
        self.send_header("Referrer-Policy", "no-referrer")
        if cookie:
            self.send_header("Set-Cookie", f"skaldoria_voter={cookie}; HttpOnly; SameSite=Strict; Path=/relay/; Max-Age=14400")
        self.end_headers()
        self.wfile.write(content)

    def _body(self):
        if self.headers.get("Content-Type", "").split(";")[0] != "application/json":
            raise RelayError(415, "Expected application/json")
        origin = self.headers.get("Origin")
        if origin and urlsplit(origin).netloc != self.headers.get("Host"):
            raise RelayError(403, "Origin does not match the relay")
        size = int(self.headers.get("Content-Length", "0"))
        if size <= 0 or size > 4 * 1024 * 1024:
            raise RelayError(413, "Invalid payload size")
        try:
            value = json.loads(self.rfile.read(size))
        except (ValueError, UnicodeError):
            raise RelayError(400, "Invalid JSON")
        if not isinstance(value, dict):
            raise RelayError(400, "Expected a JSON object")
        return value

    def _relay(self):
        path = urlsplit(self.path).path
        if path == "/relay/health":
            self._reply(200, {"ok": True})
            return True
        if not path.startswith("/relay/"):
            return False
        match = ROUTE.fullmatch(path)
        if not match:
            self._reply(404, {"error": "Unknown relay route"})
            return True
        session_id, operation = match.groups()
        token = self.headers.get("Authorization", "").removeprefix("Bearer ")
        try:
            if self.command == "GET" and operation in ("remote", "audience"):
                self._reply(200, PORTAL, "text/html")
            elif self.command == "GET" and operation == "state":
                self._reply(200, STORE.read(session_id, token))
            elif self.command == "POST" and operation == "host":
                self._reply(200, STORE.publish(session_id, token, self._body()))
            elif self.command == "DELETE" and operation == "host":
                STORE.close(session_id, token)
                self._reply(200, {"closed": True})
            elif self.command == "POST" and operation == "event":
                cookie = SimpleCookie(self.headers.get("Cookie", ""))
                cookie_value, voter = STORE.voter_key(cookie.get("skaldoria_voter").value if "skaldoria_voter" in cookie else None)
                self._reply(200, STORE.submit(session_id, token, voter, self._body()), cookie=cookie_value)
            else:
                self._reply(405, {"error": "Method not allowed"})
        except RelayError as error:
            self._reply(error.status, {"error": str(error)})
        except (ValueError, TypeError):
            self._reply(400, {"error": "Invalid request"})
        return True

    def do_GET(self):
        if not self._relay():
            super().do_GET()

    def do_POST(self):
        if not self._relay():
            self._reply(404, {"error": "Unknown route"})

    def do_DELETE(self):
        if not self._relay():
            self._reply(404, {"error": "Unknown route"})

    def log_message(self, format, *args):
        # Presenter links carry a capability in their query string; never log request URLs.
        pass


if __name__ == "__main__":
    args = argparse.ArgumentParser()
    args.add_argument("--host", default="127.0.0.1")
    args.add_argument("--port", default=8098, type=int)
    args.add_argument("--directory", default="apps/web/build/dist/wasmJs/productionExecutable")
    options = args.parse_args()
    from functools import partial
    ThreadingHTTPServer((options.host, options.port), partial(RelayHandler, directory=options.directory)).serve_forever()
