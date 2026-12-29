# Changelog

All notable changes to DocFlow API are listed here. Versions follow [Semantic Versioning](https://semver.org/).

## 1.0.0 — 2026-12-22

First release.

- AI data extraction from PNG, JPEG, and PDF invoices, with Anthropic Claude or Google Gemini chosen by configuration
- Asynchronous processing over Kafka, with retries and a dead-letter topic; results and webhooks are written through a transactional outbox, so neither is lost if Kafka is briefly down
- HMAC-SHA256 signed webhooks with retries and SSRF protection
- API key authentication with key rotation, labels, expiry warnings, and a guard against revoking a client's last active key
- Plan-based monthly quotas and per-minute rate limits (`FREE` / `PRO` / `ENTERPRISE`), one for uploads and a higher one for every other API call, each over a sliding 60-second window (no double burst at the turn of a minute), with `X-RateLimit-*` and `Retry-After` headers
- Stripe billing: Checkout, Customer Portal, and webhook-driven plan sync that is safe against out-of-order events
- Client dashboard (usage, API keys, billing) and a separate admin panel, each with its own login, and both can be open in the same browser at once without ending each other; every page uses one stylesheet, one small script and one heading font (Source Serif 4) served by the app, with nothing loaded from a CDN, has a paper-and-ledger look (ruled ledger tables, statuses as stamps, review warnings as notes), and shows times in the reader's own time zone
- A standard JSON error body for every API error, with stable error codes and UTC timestamps
- MinIO (S3-compatible) or local disk storage
- Docker Compose setup for the app and its services; only the app is reachable from the network, the database and storage passwords come from `.env`, and the app refuses to start with missing or example secrets, listing all of them at once
