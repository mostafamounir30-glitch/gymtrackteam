# GymTrack AI proxy (optional)

Keeps the Gemini API key on a server instead of inside the Android app.

```
GEMINI_API_KEY=your_key node server.js          # Node 18+, no npm install needed
```

In `local.properties` of the Android project (emulator -> host machine is `10.0.2.2`):

```
AGENT_PROXY_URL=http://10.0.2.2:8787/generate
```

Debug builds allow this plain-HTTP address. For a real deployment put the proxy behind HTTPS
and add user authentication, otherwise anyone who finds the URL can spend your quota.
The proxy only rate-limits per IP and limits the request size.
