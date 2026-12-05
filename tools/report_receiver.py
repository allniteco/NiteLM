"""Local HTTP upstream for a developer-operated HTTPS reverse proxy."""

import argparse
import json
import os
import sqlite3
import sys
import time
import uuid
from contextlib import closing
from http.server import BaseHTTPRequestHandler, HTTPServer
from pathlib import Path

RETENTION_SECONDS = 30 * 86400
PRUNE_INTERVAL_SECONDS = 3600
REPORTS_PER_MINUTE = 30
REPORT_BURST = 10


class ReportServer(HTTPServer):
    """Run retention sweeps on the same instance that owns the persistent disk."""

    next_prune = 0.0
    report_tokens = float(REPORT_BURST)
    last_refill = 0.0

    def admit_report(self):
        now = time.monotonic()
        self.report_tokens = min(
            REPORT_BURST, self.report_tokens + (now - self.last_refill) * REPORTS_PER_MINUTE / 60
        )
        self.last_refill = now
        if self.report_tokens < 1:
            return False
        self.report_tokens -= 1
        return True

    def service_actions(self):
        now = time.monotonic()
        if now < self.next_prune:
            return
        self.next_prune = now + PRUNE_INTERVAL_SECONDS
        try:
            operate(self.database, "prune")
        except sqlite3.Error:
            print("Report retention sweep failed", file=sys.stderr, flush=True)


def handler(database):
    class ReportHandler(BaseHTTPRequestHandler):
        timeout = 5

        def log_message(self, *_args):
            pass

        def do_GET(self):
            self.reply(204 if self.path == "/healthz" else 404)

        def do_POST(self):
            if self.path != "/report":
                return self.reply(404)
            if self.headers.get_content_type() != "application/json":
                return self.reply(415)
            try:
                size = int(self.headers["Content-Length"])
                if not 1 <= size <= 8192:
                    return self.reply(413)
                if not self.server.admit_report():
                    self.close_connection = True
                    return self.reply(429)
                payload = json.loads(self.rfile.read(size))
                identifier = payload["id"]
                excerpt = payload["excerpt"]
                if (
                    set(payload) != {"id", "excerpt", "category"}
                    or payload["category"] != "offensive_ai_output"
                    or str(uuid.UUID(identifier, version=4)) != identifier
                    or self.headers["Idempotency-Key"] != identifier
                    or not isinstance(excerpt, str)
                    or not excerpt.strip()
                    or len(excerpt.encode("utf-16-le")) > 2000
                ):
                    return self.reply(400)
            except (TypeError, KeyError, ValueError, AttributeError, OSError):
                return self.reply(400)
            try:
                db = sqlite3.connect(database)
                try:
                    db.execute("PRAGMA secure_delete=ON")
                    with db:
                        db.execute("DELETE FROM reports WHERE received_at < ?", (int(time.time()) - RETENTION_SECONDS,))
                        found = db.execute("SELECT excerpt FROM reports WHERE id = ?", (identifier,)).fetchone()
                        if found is None:
                            if db.execute("SELECT count(*) FROM reports").fetchone()[0] >= 10_000:
                                return self.reply(503)
                            db.execute("INSERT INTO reports (id, excerpt, received_at) VALUES (?, ?, ?)",
                                       (identifier, excerpt, int(time.time())))
                finally:
                    db.close()
            except sqlite3.Error:
                return self.reply(503)
            if found and found[0] != excerpt:
                return self.reply(409)
            self.reply(200 if found else 201, identifier)

        def reply(self, code, receipt=None):
            self.send_response(code)
            self.send_header("Content-Length", "0")
            self.send_header("Cache-Control", "no-store")
            if code == 429:
                self.send_header("Retry-After", "2")
            if receipt:
                self.send_header("Report-Receipt", receipt)
            self.end_headers()

    return ReportHandler


def prepare(database):
    db = sqlite3.connect(database)
    try:
        with db:
            db.execute("CREATE TABLE IF NOT EXISTS reports (id TEXT PRIMARY KEY, excerpt TEXT NOT NULL, received_at INTEGER NOT NULL)")
            columns = {row[1] for row in db.execute("PRAGMA table_info(reports)")}
            if "reviewed_at" not in columns:
                db.execute("ALTER TABLE reports ADD COLUMN reviewed_at INTEGER")
    finally:
        db.close()


def operate(database, action, identifier=None):
    """Operator-only access on the host with the private database mounted."""
    with closing(sqlite3.connect(database)) as db, db:
        db.execute("PRAGMA secure_delete=ON")
        if action == "prune":
            count = db.execute("DELETE FROM reports WHERE received_at < ?",
                               (int(time.time()) - RETENTION_SECONDS,)).rowcount
            return {"deleted": count}
        if action == "list":
            rows = db.execute("SELECT id, received_at, reviewed_at FROM reports "
                              "ORDER BY reviewed_at IS NOT NULL, received_at DESC LIMIT 100")
            return [{"id": key, "received_at": received, "reviewed_at": reviewed}
                    for key, received, reviewed in rows]
        if action == "show":
            row = db.execute("SELECT excerpt FROM reports WHERE id = ?", (identifier,)).fetchone()
            return {"found": row is not None, "excerpt": row[0] if row else None}
        if action == "review":
            return {"updated": db.execute("UPDATE reports SET reviewed_at = ? WHERE id = ?",
                                          (int(time.time()), identifier)).rowcount}
        if action == "delete":
            return {"deleted": db.execute("DELETE FROM reports WHERE id = ?", (identifier,)).rowcount}
        raise ValueError("Unknown operator action")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--database", required=True, type=Path)
    parser.add_argument("--port", type=int, default=int(os.environ.get("PORT", "8786")))
    parser.add_argument("--bind", default="127.0.0.1")
    parser.add_argument("--operator", choices=("list", "show", "review", "delete", "prune"))
    parser.add_argument("--id")
    arguments = parser.parse_args()
    if arguments.operator in {"show", "review", "delete"} and not arguments.id:
        parser.error("--id is required for that operator action")
    if arguments.operator and not arguments.database.is_file():
        parser.error("Operator actions require the existing report database")
    os.umask(0o077)
    prepare(arguments.database)
    if arguments.operator:
        print(json.dumps(operate(arguments.database, arguments.operator, arguments.id), ensure_ascii=True))
        return
    with ReportServer((arguments.bind, arguments.port), handler(arguments.database)) as server:
        server.database = arguments.database
        server.serve_forever()


if __name__ == "__main__":
    main()
