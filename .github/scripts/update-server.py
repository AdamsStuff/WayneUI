"""Stands in for GitHub's private releases in update-test.sh. Port 8123 wants the key and, like GitHub, sends
file downloads on to another address (8124), which refuses the key."""
import http.server, json, os, sys, threading

FOLDER = sys.argv[1]
HOST = "http://10.0.2.2"  # the emulator's name for this computer
FILES = ("WayneUI.apk", "version.txt")


class Api(http.server.BaseHTTPRequestHandler):
    def do_GET(self):
        name = self.path.strip("/")
        if self.headers.get("Authorization") != "Bearer test-key":
            return self.send_error(401)
        if name in FILES:
            self.send_response(302)
            self.send_header("Location", f"{HOST}:8124/{name}")
            self.send_header("Content-Length", "0")
            return self.end_headers()
        if name != "release.json":
            return self.send_error(404)
        body = json.dumps({"assets": [{"name": n, "url": f"{HOST}:8123/{n}"} for n in FILES]}).encode()
        self.send_response(200)
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)


class Files(http.server.SimpleHTTPRequestHandler):
    def __init__(self, *args):
        super().__init__(*args, directory=FOLDER)

    def do_GET(self):
        if self.headers.get("Authorization"):
            return self.send_error(400)
        super().do_GET()


threading.Thread(target=http.server.ThreadingHTTPServer(("", 8124), Files).serve_forever, daemon=True).start()
http.server.ThreadingHTTPServer(("", 8123), Api).serve_forever()
