# ReelGrab

Mobile-first React + Vite web interface for downloading authorized Instagram Reels and direct HTTPS videos individually or as a ZIP file.

## Local Development

```bash
npm install
npm run dev
```

## Production Build (GitHub Pages)

Configured with Vite `base: '/Instagram-downloader/'` in `vite.config.js`:

```bash
npm run build
```

Static output is generated in `dist/`. The included `.github/workflows/deploy-pages.yml` automatically builds and deploys `dist/` to GitHub Pages on push to `main`.

## Authorized API Integration

ReelGrab never scrapes Instagram profiles or bypasses login and privacy restrictions. Connect either:

1. **Secure Backend (recommended):** An HTTPS server that holds Meta OAuth credentials server-side and exposes:
   - `GET /api/status` → `{ "authorized": true, "username": "handle", "accountType": "CREATOR" }`
   - `POST /api/profile-reels` `{ "profileUrl", "username" }` → `{ "items": [...] }`
   - `POST /api/resolve-urls` `{ "urls": [...] }` → `{ "items": [...], "errors": [...] }`
2. **Direct Graph API (optional, in-memory only):** An official Meta/Instagram Graph API user token for your own authorized account.

Tokens are kept strictly in browser memory and are never written to `localStorage` or committed to code.
