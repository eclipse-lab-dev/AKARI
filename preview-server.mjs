import http from "node:http";
import fs from "node:fs";
import path from "node:path";

const ROOT = process.cwd();

function readRemoteMetadata() {
  try {
    const raw = fs.readFileSync(path.join(ROOT, "remote.json"), "utf8");
    const parsed = JSON.parse(raw);
    let notes = [];
    if (Array.isArray(parsed.releaseNotes)) {
      notes = parsed.releaseNotes.map((x) => String(x));
    } else {
      const rawNotes = String(parsed.releaseNotes || "").trim();
      if (rawNotes.startsWith("[") && rawNotes.endsWith("]")) {
        try {
          const arr = JSON.parse(rawNotes);
          notes = Array.isArray(arr) ? arr.map((x) => String(x)) : [rawNotes];
        } catch {
          notes = rawNotes.split("\n").map((s) => s.trim()).filter(Boolean);
        }
      } else {
        notes = rawNotes.split("\n").map((s) => s.trim()).filter(Boolean);
      }
    }
    return {
      version: String(parsed.latestVersion || "4.2.8"),
      versionCode: Number(parsed.latestVersionCode || 3810039),
      notes,
      apkUrl: String(
        parsed.apkUrl ||
          parsed.downloadUrl ||
          "https://github.com/eclipse-lab-dev/AKARI/releases/latest/download/AKARI-latest.apk"
      ),
    };
  } catch {
    return {
      version: "4.2.8",
      versionCode: 3810039,
      notes: [],
      apkUrl: "https://github.com/eclipse-lab-dev/AKARI/releases/latest/download/AKARI-latest.apk",
    };
  }
}

function escapeHtml(str) {
  return String(str)
    .replaceAll("&", "&amp;")
    .replaceAll("<", "&lt;")
    .replaceAll(">", "&gt;")
    .replaceAll('"', "&quot;")
    .replaceAll("'", "&#39;");
}

if (process.argv.includes("--check")) {
  readRemoteMetadata();
  console.log("AKARI Android workspace check passed.");
  process.exit(0);
}

const port = Number(process.env.PORT || 3000);

const server = http.createServer((req, res) => {
  if (req.url === "/remote.json") {
    try {
      const json = fs.readFileSync(path.join(ROOT, "remote.json"), "utf8");
      res.writeHead(200, { "Content-Type": "application/json; charset=utf-8" });
      res.end(json);
    } catch {
      res.writeHead(404, { "Content-Type": "application/json; charset=utf-8" });
      res.end(JSON.stringify({ error: "remote.json not found" }));
    }
    return;
  }

  const meta = readRemoteMetadata();
  const notesHtml = meta.notes
    .map((line) => `<li>${escapeHtml(line)}</li>`)
    .join("");

  const html = `<!doctype html>
<html lang="en">
  <head>
    <meta charset="utf-8" />
    <meta name="viewport" content="width=device-width, initial-scale=1" />
    <title>Alya Beat (AKARI) v${escapeHtml(meta.version)}</title>
    <style>
      :root {
        color-scheme: dark;
      }
      * {
        box-sizing: border-box;
      }
      body {
        margin: 0;
        min-height: 100vh;
        display: flex;
        align-items: center;
        justify-content: center;
        padding: 24px;
        background:
          radial-gradient(60% 50% at 18% 15%, rgba(168, 85, 247, 0.28), transparent 65%),
          radial-gradient(55% 45% at 85% 22%, rgba(56, 189, 248, 0.24), transparent 65%),
          radial-gradient(60% 55% at 50% 90%, rgba(236, 72, 153, 0.22), transparent 65%),
          linear-gradient(180deg, #0d1326 0%, #0b0e1e 50%, #110b1f 100%);
        color: #F1F5F9;
        font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Inter, Roboto, sans-serif;
      }
      .card {
        width: 100%;
        max-width: 520px;
        background: rgba(20, 24, 46, 0.72);
        backdrop-filter: blur(18px);
        border: 1px solid rgba(186, 230, 253, 0.22);
        border-radius: 22px;
        padding: 28px;
        box-shadow: 0 24px 60px rgba(4, 6, 18, 0.55);
      }
      .kicker {
        font-size: 11px;
        font-weight: 700;
        letter-spacing: 0.14em;
        text-transform: uppercase;
        color: #60A5FA;
        margin: 0 0 8px;
      }
      h1 {
        font-size: 28px;
        margin: 0 0 8px;
        color: #F1F5F9;
      }
      .sub {
        margin: 0 0 20px;
        color: #94A3B8;
        font-size: 14px;
        line-height: 1.5;
      }
      .notes {
        background: #1A2333;
        border: 1px solid #223047;
        border-radius: 14px;
        padding: 16px 18px;
        margin: 0 0 22px;
      }
      .notes-title {
        font-size: 12px;
        font-weight: 600;
        color: #F1F5F9;
        margin: 0 0 10px;
      }
      ul {
        margin: 0;
        padding-left: 18px;
        color: #94A3B8;
        font-size: 13px;
        line-height: 1.6;
      }
      .actions {
        display: flex;
        flex-wrap: wrap;
        gap: 12px;
      }
      a.btn {
        display: inline-flex;
        align-items: center;
        justify-content: center;
        padding: 12px 18px;
        border-radius: 12px;
        text-decoration: none;
        font-size: 14px;
        font-weight: 600;
        background: #3B82F6;
        color: #F8FAFC;
      }
      a.btn-secondary {
        background: #1A2333;
        color: #F1F5F9;
        border: 1px solid #223047;
      }
      .credit {
        margin-top: 20px;
        font-size: 12px;
        color: #94A3B8;
      }
    </style>
  </head>
  <body>
    <main class="card">
      <p class="kicker">AKARI Android · v${escapeHtml(meta.version)} (${escapeHtml(meta.versionCode)})</p>
      <h1>AKARI Music</h1>
      <p class="sub">Native Kotlin &amp; Jetpack Compose Android project (<code>com.rahul.auris</code>). Build the installable APK with GitHub Actions or Android Studio.</p>
      ${
        notesHtml
          ? `<section class="notes"><p class="notes-title">Release Notes</p><ul>${notesHtml}</ul></section>`
          : ""
      }
      <div class="actions">
        <a class="btn" href="${escapeHtml(meta.apkUrl)}" target="_blank" rel="noopener noreferrer">Download Latest APK</a>
        <a class="btn btn-secondary" href="https://github.com/eclipse-lab-dev/AKARI" target="_blank" rel="noopener noreferrer">GitHub Repository</a>
      </div>
      <p class="credit">Built by Rahul Debnath &bull; @eclipse-lab-dev</p>
    </main>
  </body>
</html>`;

  res.writeHead(200, { "Content-Type": "text/html; charset=utf-8" });
  res.end(html);
});

server.listen(port, "0.0.0.0", () => {
  console.log(`AKARI preview server listening on http://0.0.0.0:${port}`);
});
