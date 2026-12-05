CREATE TABLE IF NOT EXISTS reports (
  id TEXT PRIMARY KEY,
  excerpt TEXT NOT NULL,
  received_at INTEGER NOT NULL,
  reviewed_at INTEGER
);
CREATE INDEX IF NOT EXISTS reports_received_at ON reports(received_at);
