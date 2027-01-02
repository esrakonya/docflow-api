# DocFlow API

DocFlow API is a REST API that extracts structured data (vendor name, invoice number, amount, VAT, line items, etc.) from invoices and other documents using AI (Anthropic Claude or Google Gemini). Processing after upload is handled asynchronously via Kafka, and the result is optionally reported back through a signed webhook.

On top of the extraction pipeline, the project is a small SaaS in its own right: plan-based quotas and rate limits, Stripe billing (checkout + customer portal + webhook-driven subscription lifecycle), API key rotation, and a session-authenticated, browser-facing client dashboard.

## Table of Contents

- [Features](#features)
- [Demo video](#demo-video)
- [Screenshots](#screenshots)
- [Architecture](#architecture)
- [Requirements](#requirements)
- [Quick Start](#quick-start)
- [Environment Variables](#environment-variables)
- [Authentication](#authentication)
- [API Usage](#api-usage)
- [Error Responses](#error-responses)
- [Client Dashboard](#client-dashboard)
- [Billing](#billing)
- [Admin Panel](#admin-panel)
- [Webhooks](#webhooks)
- [Storage](#storage)
- [Testing](#testing)
- [Known Limitations](#known-limitations)

## Features

-  AI-powered data extraction from PNG, JPEG, and PDF documents
-  A provider-agnostic AI layer, switchable between Anthropic Claude and Google Gemini via configuration
-  Kafka-based asynchronous processing with automatic retries and a dead-letter topic (DLT) for fault tolerance
-  HMAC-SHA256 signed webhook notifications (with retry)
-  API key authentication with **key rotation**: a client can hold several active keys at once, each labeled, individually revocable, with a safeguard against revoking a client's last active key
-  Per-minute rate limiting (Redis), with separate limits for uploads and for every other API call, and monthly usage quotas, all plan-driven (`FREE` / `PRO` / `ENTERPRISE`)
-  **Stripe billing**: hosted Checkout for upgrades, the Stripe Customer Portal for self-service subscription management, and a webhook handler that keeps a client's plan in sync with their subscription state
-  A session-authenticated, server-rendered (Thymeleaf) **client dashboard** - usage overview, API key management, and billing, all behind a login backed by the client's own API key
-  A separate **admin panel** with its own browser login, for browsing all clients' documents, their processing status and validation warnings
-  Swappable file storage between MinIO (S3-compatible) and local disk

## Demo video

[Watch the 80-second walkthrough on YouTube](https://youtu.be/pZGzy9sr5ls): a client signs in to the dashboard, an invoice is uploaded through the REST API and read by the AI, and an admin corrects an invoice whose printed total does not match its line items.

## Screenshots

The companies and invoices below are made up. The invoices were uploaded through the API and read by the real extraction pipeline; the numbers on the screens are what it extracted.

**Admin panel: an extracted invoice, with a form to correct it**

![Invoice details in the admin panel: summary, line items, confidence and a correction form](docs/images/admin-document-detail.png)

**Admin panel: an invoice held for review, with the reason on a note**

![Admin panel invoice marked Needs review: the printed total does not match the line items plus tax](docs/images/admin-document-review.png)

**Admin panel: every client's uploads and their processing status**

![Admin panel list of uploaded documents with status and a "Needs review" filter](docs/images/admin-documents.png)

**Client dashboard: usage, API keys and billing**

![Client dashboard usage overview: plan, used credits, remaining and monthly limit](docs/images/dashboard-usage.png)

![Client dashboard API keys page: create, list and revoke keys](docs/images/dashboard-keys.png)

![Client dashboard billing page: current plan and upgrade options](docs/images/dashboard-billing.png)

**Swagger UI (admin login required)**

![Swagger UI listing the API endpoints](docs/images/swagger-ui.png)

## Architecture

```
Client → [API Key Auth] → DocumentController
                                  │
                       (file validation, rate limiting, quota check)
                                  │
                        Save to storage (MinIO / local)
                                  │
                        Kafka: "document-uploaded"
                                  │
                        DocumentProcessingWorker (consumer)
                                  │
                        Send to AI (Claude / Gemini)
                                  │
                        Write result to DB (ExtractedData + line items)
                                  │
                        Send signed webhook (if configured)
```

On failure, Kafka's `@RetryableTopic` mechanism retries up to 3 times with exponential backoff (2s, then doubling); as a last resort, the message is routed to a dead-letter topic (`document-uploaded-dlt`).

Separately from the document pipeline, three independent Spring Security filter chains cover three different kinds of caller - see [Authentication](#authentication)

### Tech Stack

| Layer | Technology |
|---|---|
| Runtime | Java 21, Spring Boot 3.5 |
| Database | PostgreSQL + Flyway migrations |
| Messaging | Apache Kafka |
| Cache / Rate limiting | Redis |
| File storage | MinIO (S3-compatible) or local disk |
| AI | Spring AI (Anthropic Claude / Google Gemini) |
| Billing | Stripe (Checkout, Customer Portal, Webhooks) |
| Admin panel & client dashboard | Thymeleaf |
| API documentation | springdoc-openapi (Swagger UI) |

## Requirements

- **Java 21** (JDK), only for [running without Docker](#running-without-docker-for-development); the Docker setup builds the app inside a container
- **Docker & Docker Compose** (to spin up Postgres, Kafka, Redis, and MinIO)
- An **Anthropic** and/or **Google Gemini** API key
- A **Stripe** account (test mode is fine) only if you want billing. Without one, leave the Stripe values in `.env` empty: the app runs, and the plans are shown as not available for purchase

## Quick Start

### 1. Clone

```bash
git clone https://github.com/esrakonya/docflow-api.git
cd docflow-api
```

### 2. Configure

```bash
cp .env.example .env
```

Open `.env` and fill in:

- **An AI key**: `ANTHROPIC_API_KEY` or `GEMINI_API_KEY`. You don't need both; `AI_PROVIDER` selects which one is used.
- **`ADMIN_PASSWORD`**: at least 12 characters. This is the admin panel password.
- **`JWT_SECRET`**: paste the output of `openssl rand -base64 48`.
- **`SPRING_DATASOURCE_PASSWORD`** and **`MINIO_SECRET_KEY`**: the database and file storage passwords, at least 12 characters each. Paste the output of `openssl rand -hex 24` into each (run it twice, so they differ). `docker-compose.yml` gives the same values to Postgres and MinIO, so the app and the services always agree.

The app refuses to start while any of these is missing or still an example value. It lists every wrong variable at once, under `APPLICATION FAILED TO START` in the log (`docker compose logs app`), so you can fix them all before the next start. Everything else has working defaults for this Docker setup; see [Environment Variables](#environment-variables). Stripe is optional and stays empty unless you set up [Billing](#billing).

> This step must come before step 3: `docker-compose.yml` reads `.env` via `env_file`, and `docker compose up` refuses to start if the file is missing.

### 3. Start everything

```bash
docker compose up -d --build
```

The first build downloads the base images and all Maven dependencies and takes 5-10 minutes, depending on your connection (about 9 minutes in our test on a clean machine). Later builds reuse the downloaded dependencies and finish in seconds. The app waits for Postgres to be healthy before it starts.

| Service     | Port |
|-------------|------|
| DocFlow API | 8080 |
| PostgreSQL  | 5432 |
| Kafka       | 9092 |
| Redis       | 6379 |
| MinIO (API) | 9000 |
| Zipkin      | 9411 |

Only the app's port (8080) is reachable from other machines. The other ports are bound to `127.0.0.1`: you can reach them from the server itself (for example with a database client, or when [running without Docker](#running-without-docker-for-development)), but not from the network. This matters on Linux servers, where Docker opens published ports past the host firewall (`ufw`).

> **Changing the database password later.** Postgres takes `SPRING_DATASOURCE_PASSWORD` only when it creates the database, on the very first start. If you change the value in `.env` afterwards, change it in the database too, before restarting the app: `docker exec docflow-db psql -U user -d docflow_db -c "ALTER USER \"user\" PASSWORD 'new-password';"` (use your `SPRING_DATASOURCE_USERNAME` in place of `user`). MinIO reads `MINIO_SECRET_KEY` on every start, so a new value there only needs `docker compose up -d`.

Open `http://localhost:9411` to see request traces in Zipkin.

> Note: the MinIO service runs `bitnamilegacy/minio` 2025.5.24, pinned by its digest, not `minio/minio`. MinIO stopped publishing free images in October 2025 and has since archived the open-source project, and Bitnami moved its image to `bitnamilegacy`, where it no longer receives updates. See [Known Limitations](#known-limitations). The Bitnami image has no web console. To list buckets, run `docker exec docflow-minio mc ls local`.

On first startup the app seeds an admin user from `ADMIN_USERNAME` and `ADMIN_PASSWORD` (see [Admin Panel](#admin-panel)) and creates the MinIO bucket if it doesn't exist.

### 4. Verify

Give the app a few seconds to start, then:

```bash
curl -s -o /dev/null -w "%{http_code}\n" http://localhost:8080/dashboard/login
```

You should see `200`. To follow the logs: `docker compose logs -f app`.

Health check (public, for Docker/load balancers): `curl http://localhost:8080/actuator/health` returns `{"status":"UP"}`. The Docker image uses this endpoint as its `HEALTHCHECK`, so `docker ps` shows the app as `healthy` or `unhealthy` (for example, when Redis or Postgres is down). Docker only reports the status; restarting an unhealthy container is up to your orchestrator.

Swagger UI (`http://localhost:8080/swagger-ui/index.html`) opens after logging in as admin. Use **Authorize** to try requests: `ApiKeyAuth` for client endpoints, `BearerAuth` (a JWT from `POST /api/v1/auth/login`) for admin endpoints. Other actuator endpoints are restricted to admins.

### Running without Docker (for development)

Start only the infrastructure, then run the app from your machine (it reads the same `.env` file):

```bash
docker compose up -d postgres kafka redis minio zipkin
./mvnw spring-boot:run
```

## Environment Variables

| Variable | Required? | Default | Description |
|---|---|---|---|
| `SPRING_DATASOURCE_URL` | Yes | — | Postgres JDBC URL |
| `SPRING_DATASOURCE_USERNAME` | Yes | — | Postgres username. `docker-compose.yml` creates the database user with it on the first start |
| `SPRING_DATASOURCE_PASSWORD` | Yes | — | Postgres password, at least 12 characters; the app does not start with a shorter one or an example value. `docker-compose.yml` creates the database with it on the first start |
| `SPRING_KAFKA_BOOTSTRAP_SERVERS` | Yes | — | Kafka bootstrap servers |
| `SPRING_DATA_REDIS_HOST` | Yes | — | Redis host |
| `SPRING_DATA_REDIS_PORT` | Yes | — | Redis port |
| `JWT_SECRET` | Yes | — | Base64 secret used to sign admin JWTs, at least 32 bytes. Generate one with `openssl rand -base64 48`. The app does not start without a usable value |
| `ADMIN_USERNAME` | Yes | — | Username of the one admin user, for the admin panel and the admin API. Checked on every startup: if it changes, the old admin user is removed (see [Admin Panel](#admin-panel)) |
| `ADMIN_PASSWORD` | Yes | — | Password for that admin user, at least 12 characters; the app does not start with a shorter one or the example value. Checked on every startup: change it and restart to change the admin password, which also revokes every admin JWT and ends every admin panel session (see [Admin Panel](#admin-panel)) |
| `AI_PROVIDER` | Yes | — | `anthropic` or `google` |
| `ANTHROPIC_API_KEY` | Yes, if `AI_PROVIDER=anthropic` | — | Anthropic Claude API key |
| `GEMINI_API_KEY` | Yes, if `AI_PROVIDER=google` | — | Google Gemini API key |
| `STORAGE_TYPE` | Yes | — | `minio` or `local` |
| `MINIO_ENDPOINT` | Yes, if `STORAGE_TYPE=minio` | — | MinIO endpoint URL |
| `MINIO_ACCESS_KEY` | Yes, if `STORAGE_TYPE=minio` | — | MinIO access key |
| `MINIO_SECRET_KEY` | Yes, if `STORAGE_TYPE=minio` | — | MinIO secret key, at least 12 characters; the app does not start with a shorter one or an example value. `docker-compose.yml` uses it as MinIO's root password, so the Docker setup needs it even with `STORAGE_TYPE=local` |
| `MINIO_BUCKET` | Yes, if `STORAGE_TYPE=minio` | — | Bucket name (created automatically on startup if missing) |
| `STORAGE_RETENTION_DAYS` | No | `30` | Days to keep uploaded files; `0` keeps them forever (see [Storage](#storage)) |
| `STRIPE_SECRET_KEY` | Yes, for billing | — | Stripe secret key (`sk_test_...` / `sk_live_...`) |
| `STRIPE_WEBHOOK_SECRET` | Yes, for billing | — | Signing secret for the `/api/v1/webhooks/stripe` endpoint |
| `STRIPE_SUCCESS_URL` | Yes, for billing | — | Where Stripe Checkout redirects on success (e.g. `http://localhost:8080/payment/success`) |
| `STRIPE_CANCEL_URL` | Yes, for billing | — | Where Stripe Checkout redirects on cancellation |
| `STRIPE_PORTAL_RETURN_URL` | Yes, for billing | — | Where the Stripe Customer Portal sends the client back (e.g. `http://localhost:8080/dashboard/billing`) |
| `STRIPE_PRICE_PRO` | Yes, to sell PRO | — | Stripe price id (`price_...`) for the PRO plan. Applied to the plan on every startup; if empty, PRO cannot be purchased |
| `STRIPE_PRICE_ENTERPRISE` | Yes, to sell ENTERPRISE | — | Stripe price id (`price_...`) for the ENTERPRISE plan. Same behavior as above |
| `SESSION_COOKIE_SECURE` | No | `true` | Set to `false` only for local HTTP development of the dashboard; must be `true` (or omitted) wherever the app is served over HTTPS |

> 🔒 **Security note:** `ADMIN_USERNAME` and `ADMIN_PASSWORD` must be explicitly configured. The application does not provide a default admin username or password.

See `.env.example` for a ready-to-copy template with all of the above.

## Authentication

There is no single login system - four independent Spring Security filter chains cover four different kinds of caller, and they don't share sessions, tokens, or trust:

| Chain | Covers | Mechanism | Who uses it |
|---|---|---|---|
| API key | `/api/v1/documents/**`, `/api/v1/me/**`, `/api/v1/billing/**` | `X-API-KEY` header, stateless | Machine clients integrating with the API |
| Dashboard session | `/dashboard/**` | Session cookie, obtained by logging in with an API key | A human using the client dashboard in a browser |
| Admin session | `/admin/**`, Swagger UI | Session cookie, obtained by logging in at `/admin/login` with the admin username and password | A human using the admin panel in a browser |
| Admin JWT | `/api/v1/admin/**`, actuator endpoints | `Authorization: Bearer <jwt>`, stateless | Admin tooling / scripts |

- A dashboard session is established by exchanging a valid API key for a cookie (see [Client Dashboard](#client-dashboard)) — it is not usable against `/api/v1/**` endpoints, and an API key is not usable against `/dashboard/**`. The admin side is split the same way: the session cookie from `/admin/login` only opens `/admin/**` pages and Swagger UI, and a JWT from `POST /api/v1/auth/login` only works against `/api/v1/admin/**` and actuator endpoints.
- One browser can be logged in to the dashboard and the admin panel at the same time. Both logins ride on the same session cookie but are stored apart, each with its own CSRF token, so logging out of one, or having one ended (a changed admin password, a suspended client), leaves the other logged in. An admin login does not open the dashboard; it still asks for an API key.

## API Usage

All `/api/v1/documents/**`, `/api/v1/me/**` and `/api/v1/billing/**` endpoints require an `X-API-KEY` header.

All times the API sends (in JSON and in headers such as `X-API-Key-Expires-At`) are ISO-8601 in UTC, ending in `Z`, whatever time zone the server runs in. Invoice dates (`invoiceDate`, `dueDate`) are plain dates without a time. The dashboard and admin pages show times in the reader's own time zone; with JavaScript turned off they show them in UTC, labelled `UTC`.

### Registering a new client

Client registration itself requires an admin JWT (see below for how to obtain one):

```bash
curl -X POST http://localhost:8080/api/v1/admin/clients \
  -H "Authorization: Bearer <admin-jwt>" \
  -H "Content-Type: application/json" \
  -d '{"name": "Acme Inc."}'
```

Response:
```json
{
  "clientId": "b3f1...",
  "companyName": "Acme Inc.",
  "rawApiKey": "save-this-key-it-will-not-be-shown-again",
  "webhookSecret": "used-to-verify-webhook-signatures"
}
```

> ⚠️ `rawApiKey` is shown only once in this response — the server only stores its hash. If you lose it, issue a new one (see below) rather than re-registering.

New clients start on the `FREE` plan (100 documents/month, 5 uploads and 60 other API calls per minute). `PRO` (1,000/month, 60 uploads and 600 calls per minute) and `ENTERPRISE` (10,000/month, 500 uploads and 3,000 calls per minute) are available via [Billing](#billing).

### Managing API keys

A client can hold several active keys at once (e.g. one per environment or integration).

**Issue an additional key for yourself:**
```bash
curl -X POST http://localhost:8080/api/v1/me/keys \
  -H "X-API-KEY: <rawApiKey>" \
  -H "Content-Type: application/json" \
  -d '{"label": "Production server"}'
```

**List your keys:**
```bash
curl http://localhost:8080/api/v1/me/keys \
  -H "X-API-KEY: <rawApiKey>"
```

**Revoke a key:**
```bash
curl -X DELETE http://localhost:8080/api/v1/me/keys/{keyId} \
  -H "X-API-KEY: <rawApiKey>"
```

Revoking a client's *last* active key is rejected (`409 Conflict`) - issue a replacement first.

An admin can also issue a key on a client's behalf:
```bash
curl -X POST http://localhost:8080/api/v1/admin/clients/{clientId}/keys \
  -H "Authorization: Bearer <admin-jwt>" \
  -H "Content-Type: application/json" \
  -d '{"label": "Issued by support"}'
```

### Uploading a document

```bash
curl -X POST http://localhost:8080/api/v1/documents/upload \
  -H "X-API-KEY: <rawApiKey>" \
  -F "file=@invoice.pdf" \
  -F "callbackUrl=https://your-system.com/webhooks/docflow"
```

`callbackUrl` is optional; if provided, a signed webhook is sent once processing completes. It must be a public `http` or `https` URL: anything else (for example `localhost`, a private IP, or a host that cannot be resolved) is rejected at upload with `400 INVALID_REQUEST`, before the file is stored or any quota is used.

Response headers show your **monthly** document quota (it resets on the 1st of each calendar month):
```
X-Quota-Limit: 100
X-Quota-Remaining: 97
```
The same response also shows your **per-minute** rate limit (FREE: 5, PRO: 60, ENTERPRISE: 500 uploads per minute):
```
X-RateLimit-Limit: 5
X-RateLimit-Remaining: 4
X-RateLimit-Reset: 42
```
The limit covers any 60 seconds, not a clock minute, so you cannot send a full limit at the end of one minute and another at the start of the next. Requests count a little less each second as they get older: halfway through the next minute, half of them still count. `X-RateLimit-Remaining` is how many more you can send right now. `X-RateLimit-Reset` is the number of seconds until your full limit is back (at most 120: a request still counts, less and less, until the end of the next clock minute). Both are numbers of seconds, not clock times, so they work even if your clock differs from the server's. A batch upload counts as one request, however many files it carries. An upload that is rejected after the check (for example `400` for an unsupported file) still counts, and its response carries the same headers. A request refused with `429` does not count, so retrying does not keep you locked out for longer.

Every other API-key call (listing and reading documents, `/me/**`, `/billing/**`) has its own per-minute limit and its own count: FREE 60, PRO 600, ENTERPRISE 3,000. Polling a document for its result therefore never uses up your uploads. These responses carry the same `X-RateLimit-*` headers, describing this limit, and a call that is rejected later (for example `404` for an unknown document id) still counts. Over the limit, the answer is the same `429 RATE_LIMIT_EXCEEDED` with `Retry-After` described below. If Redis is unreachable, these calls go through without a limit and without the headers, while uploads are refused with `503 RATE_LIMIT_UNAVAILABLE`: an upload costs an AI call, reading a result does not.

When a limit is used up, the request is answered with `429 RATE_LIMIT_EXCEEDED`, the same `X-RateLimit-*` headers, and a standard `Retry-After` header: the seconds until your next request is allowed (usually much shorter than `X-RateLimit-Reset`). Many HTTP clients read `Retry-After` and wait by themselves. A `429 QUOTA_EXCEEDED` (monthly quota) has no `Retry-After`: waiting a minute will not help. The quota resets on the 1st of the month, and a higher plan has a higher quota.

### Batch upload

```bash
curl -X POST http://localhost:8080/api/v1/documents/upload/batch \
  -H "X-API-KEY: <rawApiKey>" \
  -F "files=@invoice1.pdf" \
  -F "files=@invoice2.png"
```

### Listing documents (paginated)

```bash
curl "http://localhost:8080/api/v1/documents?page=0&size=20&sort=uploadedAt,desc" \
  -H "X-API-KEY: <rawApiKey>"
```

Response:
```json
{
  "content": [
    { "id": "54d46f13-5c71-4f63-9bf4-1704626fb865", "status": "PROCESSED" }
  ],
  "page": { "size": 20, "number": 0, "totalElements": 1, "totalPages": 1 }
}
```

`page` is zero-based; `size` is 20 unless you send one, and at most 2000. `sort` accepts `uploadedAt`, `processedAt`, `status` and `originalFilename`, each with `,asc` or `,desc`; any other field is answered with `400 INVALID_PARAMETER`. Without `sort`, the newest upload comes first (`uploadedAt,desc`).

### Getting a single document's detail

```bash
curl http://localhost:8080/api/v1/documents/{id} \
  -H "X-API-KEY: <rawApiKey>"
```

Response:
```json
{
  "id": "54d46f13-5c71-4f63-9bf4-1704626fb865",
  "status": "PROCESSED",
  "result": {
    "vendorName": "Aydın Ofis Malzemeleri Ltd. Şti.",
    "invoiceNumber": "INV-2026-00481",
    "invoiceDate": "2026-06-10",
    "dueDate": "2026-07-10",
    "currency": "TRY",
    "totalAmount": 11247.00,
    "taxAmount": 1874.50,
    "lineItems": [
      { "description": "A4 Fotokopi Kağıdı (5'li Paket)", "quantity": 10.00, "unitPrice": 145.00, "lineTotal": 1450.00 }
    ],
    "confidence": 0.950
  },
  "warnings": []
}
```

`result` has the same shape as the webhook payload. It is `null` until processing finishes, so poll until `status` is `PROCESSED` (or `NEEDS_REVIEW`), then read `result`. If
processing fails, `status` becomes `FAILED` and `result` stays `null`.

`warnings` lists the checks the extracted data failed, for example a low confidence score or a total that doesn't match the line items plus tax. A document with warnings stays in
status `NEEDS_REVIEW` until an admin corrects it. After a correction the status is `PROCESSED`, and any warnings that still apply stay in the list. The list is empty when
there is nothing to report, and it is never `null`.


> Note: This endpoint only returns documents belonging to the requesting client; providing another client's document ID returns a `404`.

### Checking your usage

```bash
curl http://localhost:8080/api/v1/me/usage \
  -H "X-API-KEY: <rawApiKey>"
```

### Supported file types and limits

- Formats: `image/png`, `image/jpeg`, `application/pdf` (detected from file content via Apache Tika, not just the extension)
- Max file size: 10 MB per file, 50 MB per request (enforced both by Spring's multipart limits and by the application's own validation)

## Error Responses

Every error from the JSON API (`/api/v1/**`) has the same body, whether it comes from authentication, validation or the application itself:

```json
{
  "code": "QUOTA_EXCEEDED",
  "message": "Monthly quota exceeded for your current plan.",
  "timestamp": "2026-12-18T14:03:12.481237Z",
  "details": ["Please upgrade your plan for higher limits."]
}
```

- `code`: a fixed identifier for the kind of error. **Branch on this in your client code.** Codes are part of the API contract and will not change.
- `message`: a human-readable explanation. Show it or log it, but don't parse it: the wording may be improved at any time.
- `timestamp`: when the error happened, in ISO-8601 UTC.
- `details`: extra information, for example one entry per invalid field for `VALIDATION_FAILED`. It is an empty list when there is nothing to add, never `null`.

| Status | Code | When |
|---|---|---|
| 400 | `INVALID_REQUEST` | The request is understood but not allowed, for example an empty file or an unsupported file type |
| 400 | `VALIDATION_FAILED` | One or more fields in the JSON body are invalid; `details` lists them |
| 400 | `MALFORMED_REQUEST` | The body is missing or is not valid JSON |
| 400 | `INVALID_PARAMETER` | A query or path parameter has the wrong type or value, for example a non-UUID document ID or a `sort` field the list does not offer |
| 400 | `MISSING_PARAMETER` | A required query parameter (such as `targetPlan`) or multipart part (such as `file`) is missing |
| 400 | `INVALID_PLAN` | `targetPlan` is not a known plan, or the plan cannot be bought (for example `FREE`, or a plan whose Stripe price is not set) |
| 401 | `AUTHENTICATION_REQUIRED` | No `X-API-KEY` header, or no `Authorization: Bearer` token on admin endpoints |
| 401 | `INVALID_API_KEY` | The API key does not exist or has been revoked |
| 401 | `CLIENT_NOT_ACTIVE` | The API key is valid but the client account is not active |
| 401 | `TOKEN_EXPIRED` | The admin JWT has expired; log in again |
| 401 | `INVALID_TOKEN` | The admin JWT is malformed or its signature is wrong |
| 401 | `TOKEN_REVOKED` | The admin JWT was valid, but the admin password has changed since or the admin no longer exists; log in again |
| 401 | `INVALID_CREDENTIALS` | Wrong admin username or password at `POST /api/v1/auth/login` |
| 403 | `ACCESS_DENIED` | The credentials are valid but do not give access to this endpoint |
| 404 | `RESOURCE_NOT_FOUND` | The resource does not exist or does not belong to your client |
| 404 | `ROUTE_NOT_FOUND` | The endpoint does not exist |
| 405 | `METHOD_NOT_ALLOWED` | The endpoint exists but not for this HTTP method; the `Allow` header lists the ones it accepts |
| 409 | `LAST_ACTIVE_KEY` | Revoking this key would leave the client with no active API key |
| 409 | `SUBSCRIPTION_EXISTS` | An upgrade was requested while a subscription is already active; use the billing portal to change plans |
| 409 | `NO_BILLING_ACCOUNT` | The billing portal was requested before the client has ever subscribed |
| 413 | `FILE_TOO_LARGE` | The upload is over the size limit (10 MB per file, 50 MB per request) |
| 415 | `UNSUPPORTED_MEDIA_TYPE` | The `Content-Type` header is not accepted by this endpoint |
| 429 | `QUOTA_EXCEEDED` | The monthly document quota of your plan is used up |
| 429 | `RATE_LIMIT_EXCEEDED` | Too many uploads in a minute (with `Retry-After`, see [Uploading a document](#uploading-a-document)), or too many failed admin login attempts |
| 500 | `INTERNAL_SERVER_ERROR` | An unexpected error on the server; it is logged with the full stack trace |
| 500 | `STORAGE_ERROR` | The file could not be stored or read; the cause is in the server log |
| 500 | `SECURITY_ERROR` | A cryptographic operation, such as hashing, failed |
| 502 | `PAYMENT_PROVIDER_ERROR` | Stripe could not complete the request (a network or Stripe-side problem); try again later |
| 503 | `RATE_LIMIT_UNAVAILABLE` | An upload could not be checked against the rate limit because Redis is unreachable; retry later. Other API calls go through while Redis is down |
| 503 | `BILLING_NOT_CONFIGURED` | Stripe keys are not set on this server |

Errors with status 500 and 503 are server problems, not mistakes in the request. Retrying with a delay is safe for 503; for 500, check the server logs.

## Client Dashboard

A server-rendered dashboard at `http://localhost:8080/dashboard` lets a client manage their account in a browser, authenticated by session cookie rather than an API key header on every request.

**Logging in** (`GET /dashboard/login`): enter any one of your active API keys. This exchanges it for a session cookie - the key itself is never stored in the browser.

Scripts can log in without the form: read a CSRF token from `GET /dashboard/csrf` (keep the session cookie it sets), then send `POST /dashboard/login` with `Content-Type: application/json`, the token in the header named by `headerName`, and `{"apiKey": "..."}`. A failed login answers `401` with the [standard error body](#error-responses) and the same codes as the API: `INVALID_API_KEY` or `CLIENT_NOT_ACTIVE`.

Once logged in:

| Page | URL | What it does |
|---|---|---|
| Usage overview | `/dashboard` | Current plan, monthly quota used, rate limit |
| API Keys | `/dashboard/keys` | List, create, and revoke API keys (a thin, session-authenticated layer over the same logic as `/api/v1/me/keys`) |
| Billing | `/dashboard/billing` | View current plan, start a Stripe Checkout upgrade, or open the Stripe Customer Portal to manage an existing subscription |

Logging out (button in the header on every page) ends the dashboard login server-side; the same cookie will not open the dashboard again afterward. An admin panel login in the same browser is not affected.

Each dashboard request reloads the client's current plan and status from the database, so a plan change (for example, after a Stripe upgrade) shows up on the next page load without logging in again. If the account is suspended or deactivated, the next dashboard request ends the dashboard login and redirects to the login page with an "account is no longer active" message.

## Billing

Billing is handled entirely through Stripe:

- **Setting up prices**: in your Stripe dashboard, create a recurring price for the PRO and ENTERPRISE plans, then put their ids in `STRIPE_PRICE_PRO` and `STRIPE_PRICE_ENTERPRISE` and restart the app. Until a price id is set, upgrading to that plan returns "This plan is not available for purchase."
- **Upgrading**: `POST /api/v1/billing/upgrade?targetPlan=PRO` (or `ENTERPRISE`) creates a Stripe Checkout session and returns its URL (`{"checkoutUrl": "..."}`) — or, from the dashboard, clicking "Upgrade" does the same and redirects the browser directly.
- **Managing an existing subscription**: `POST /api/v1/billing/portal` returns a Stripe Customer Portal URL (`{"portalUrl": "..."}`), where a client can update payment methods, change plans, or cancel. Leaving the portal returns the client to `STRIPE_PORTAL_RETURN_URL`.
- **Changing plans**: a client who already has a subscription cannot start a second Checkout; the upgrade request is rejected with a message pointing to the billing portal. For plan changes to work there, enable "Customers can switch plans" in your Stripe dashboard (Settings → Billing → Customer portal) and add the PRO and ENTERPRISE prices to it.
- **Staying in sync**: `POST /api/v1/webhooks/stripe` receives Stripe's webhook events (signature-verified using `STRIPE_WEBHOOK_SECRET`) and updates the client's plan as their subscription changes — this is what actually applies an upgrade/downgrade/cancellation, not the redirect back from Checkout. Stripe does not send events in order, so each event is only taken as a sign that the subscription changed: the app reads the subscription's current state from Stripe and applies that. Events can arrive in any order and the plan still ends up right.
- After Checkout, Stripe redirects the browser to `STRIPE_SUCCESS_URL` or `STRIPE_CANCEL_URL` (by default, `/payment/success` and `/payment/cancel`), which render a plain confirmation page with a link back into the dashboard. The plan change itself may land a moment after that page renders, since it depends on the webhook above.

## Admin Panel

Open `http://localhost:8080/admin/dashboard` in a browser and log in with `ADMIN_USERNAME` and `ADMIN_PASSWORD`. The dashboard lists all clients' documents and their processing status, paginated. Click a document to see its extracted data and validation warnings. Use **Log out** in the top bar to end the session.

The admin REST endpoints (`/api/v1/admin/**`) are meant for scripts and use a JWT instead, obtained via:

```bash
curl -X POST http://localhost:8080/api/v1/auth/login \
  -H "Content-Type: application/json" \
  -d '{"username": "admin", "password": "<your ADMIN_PASSWORD>"}'
```

Use the `ADMIN_USERNAME` and `ADMIN_PASSWORD` from your `.env` (`admin` is the example username).

Response: `{"token": "<jwt>"}`. Use it as `Authorization: Bearer <jwt>` on subsequent requests.

The token is valid for 24 hours. On every request it is checked against the admin user in the database, so it stops working early, with `401 TOKEN_REVOKED`, when:

- the admin password is changed (see below), or
- the admin user no longer exists.

**Changing the admin password.** Set a new `ADMIN_PASSWORD` and restart the application. On startup, the configured password is compared with the stored one. If they differ, the stored password is replaced, every admin JWT issued before is revoked, and the log shows `Admin password for <username> changed from ADMIN_PASSWORD`. Admin panel sessions already open in a browser end too: their next page load goes to the login page with "Your session ended because the admin password was changed". The same happens to sessions of an admin user that no longer exists.

**Changing the admin username.** There is one admin user, and `ADMIN_USERNAME` names it. Set a new `ADMIN_USERNAME` and restart: the new admin user is created with `ADMIN_PASSWORD`, and every other admin user is removed, so the old name and password stop working. Their tokens and browser sessions end too. The log shows `Removed admin user '<old name>': ADMIN_USERNAME is now '<new name>'`. Admin users added to the database by hand are removed the same way.

If a token may have leaked, changing the password is how you cancel it. Changing `JWT_SECRET` also cancels every token, but it affects all admins at once and needs the new secret on every instance.

**Failed login limit.** After 5 failed attempts from the same IP for the same username, admin login is locked for 15 minutes, even if the password is correct: `POST /api/v1/auth/login` answers `429 RATE_LIMIT_EXCEEDED`, and the browser login at `/admin/login` shows a "Too many failed attempts" message. Both logins share the same counter. A successful login resets the count. The lock is per IP + username pair, so an attacker cannot lock the real admin out from a different address. Use a strong `ADMIN_PASSWORD` anyway: the limit slows guessing down, it does not replace a good password.

The counter is kept in memory: it resets when the application restarts, and each instance keeps its own count. If you run behind a reverse proxy or load balancer, set `server.forward-headers-strategy=native` (or `framework`) so the client IP is read from the proxy's forwarding headers; otherwise every request appears to come from the proxy's IP and all users share one counter.

### Reviewing documents

After extraction, a validator checks the result. If it finds a problem (a low confidence score, a total that doesn't match the line items plus tax, a missing vendor name), the document gets status `NEEDS_REVIEW` instead of `PROCESSED`, and the reasons are saved as `warnings`.

1. Find the document on `/admin/dashboard`. Click **Needs review** (or open `/admin/dashboard?status=NEEDS_REVIEW`) to list only the documents waiting for review; they are also highlighted in the list. Open `/admin/dashboard/document/{documentId}` to see the extracted data and its warnings.
2. Fix the values in the **Correct extracted data** form on the same page and click **Save correction**. The form is filled with the current values, so only change what is wrong. Scripts can send the same correction to the REST endpoint instead:

```bash
  curl -X PUT http://localhost:8080/api/v1/admin/documents/{documentId}/correction \
    -H "Authorization: Bearer <admin-jwt>" \
    -H "Content-Type: application/json" \
    -d '{"vendorName": "Aydin Office Supplies", "invoiceNumber": "INV-2026-00481", "invoiceDate": "2026-06-10", "totalAmount": 11247.00, "taxAmount": 1874.50, "currency": "TRY"}'
 ```

`vendorName`, `invoiceNumber`, `invoiceDate` and `totalAmount` are required, and `vendorName` and `invoiceNumber` cannot be blank. The request replaces these six fields as a whole, so send `taxAmount` and `currency` too, or they are cleared. The response is `204 No Content`, or `404` if the document has no extracted data.

3. The validator runs again on the corrected data and refreshes `warnings`. The document becomes `PROCESSED` even if a warning still applies, because a person has approved the data. If the document has a `callbackUrl`, a second webhook is sent with the corrected `result` (see [Webhooks](#webhooks)).

## Webhooks

When a document finishes processing and a `callbackUrl` was provided, a `POST` request is sent in the following format:

```
POST {callbackUrl}
X-DocFlow-Signature: <hmac-sha256-signature>
Content-Type: application/json

{
  "documentId": "3f6c1e2a-...",
  "status": "NEEDS_REVIEW",
  "result": { "vendorName": "Test Store", "totalAmount": 500.00, ... },
  "warnings": ["Mathematical inconsistency! Extracted: 500.00, Calculated: 118.00"]
}
```

`status` is one of:

- `PROCESSED`: the data passed all checks. `warnings` is empty.
- `NEEDS_REVIEW`: the data was extracted but failed a check; `warnings` says which. An admin can correct it, which sends a second webhook (see below).
- `FAILED`: the document could not be processed, even after retries. `result` is `null` and `warnings` is empty. Error details are not sent, because they can contain internal information. Upload the document again, or contact the operator if it keeps failing.

`result` has the same fields as in [Getting a single document's detail](#getting-a-single-documents-detail). `warnings` is always a list, never `null`.

The webhook is saved together with the document's new status (outbox pattern) and sent within a few seconds. It is not lost if the message broker is briefly unavailable, and it is never sent for a status change that did not happen.

Verify every webhook before trusting it. `X-DocFlow-Signature` is the HMAC-SHA256 of the **raw request body**, keyed with the `webhookSecret` you received at client registration, written as lowercase hex. Compute it over the bytes exactly as received (before parsing the JSON) and compare in constant time:

```python
import hashlib, hmac

def is_valid(raw_body: bytes, signature: str, webhook_secret: str) -> bool:
    expected = hmac.new(webhook_secret.encode(), raw_body, hashlib.sha256).hexdigest()
    return hmac.compare_digest(expected, signature)
```

If delivery fails (e.g. the target server is unreachable), the system retries a few times with increasing delays; if all attempts fail, the error is logged.

A document can produce more than one webhook. If it lands in `NEEDS_REVIEW` and an admin corrects it, a second webhook is sent with `status: "PROCESSED"` and the corrected `result`. Retries can also deliver the same webhook twice. Treat `documentId` as the key: update the record you already have instead of inserting a new one.

Webhook URLs pointing to `localhost`, private IP ranges (`10.x`, `192.168.x`, etc.), or cloud metadata addresses (`169.254.169.254`) are rejected (SSRF protection). The check runs twice: at upload, so a wrong URL is reported to you immediately, and again right before delivery, because the IP address a domain name points to can change in between (DNS rebinding).

## Storage

The `STORAGE_TYPE` environment variable can be set to `minio` (default) or `local`. When set to `local`, files are saved under `app.upload.dir` (default `./uploads`).

Both storage backends have a scheduled cleanup job that runs every night at 03:00 and deletes uploaded files older than `STORAGE_RETENTION_DAYS` days (default `30`). Set it to `0` to keep files forever; a negative value stops the application at startup. Only the original uploaded file is deleted: the document record and its extracted data stay in the database and remain available through the API.

## Testing

```bash
./mvnw test
```

Integration tests use Testcontainers (real Postgres and Kafka containers) — Docker must be running to execute them. There is no MinIO container in the test setup: every test mocks `S3Client`/`StorageService`, so nothing in the suite talks to real object storage.

Coverage includes an end-to-end authentication suite (`AuthIntegrationTest`) that drives the filter chains above over real HTTP — API key issuance/revocation/suspension, the full dashboard cookie+CSRF login/logout cycle, and admin JWT issuance/rejection — without mocking the client-lookup service, so it exercises the real database-backed authentication logic rather than asserting against stubbed responses.

## Known Limitations

Known gaps, so you can plan around them:

**Security and accounts**
- There is one admin account, named by `ADMIN_USERNAME`. There are no admin roles or additional admin users.
- The admin password is changed only through `ADMIN_PASSWORD` and a restart; there is no password change in the app and no forced change on first login.
- The failed-login counter is kept in memory: it resets on restart and each instance counts separately (see [Admin Panel](#admin-panel)).
- Uploaded files are checked for type and size, but not scanned for viruses or malware.
- The MinIO image in `docker-compose.yml` (`bitnamilegacy/minio` 2025.5.24) no longer receives security updates, because MinIO stopped publishing free images and Bitnami stopped updating its copy. In this setup MinIO is reachable only from the server itself and from the other containers. If that is not enough for you, set `STORAGE_TYPE=local`, or point `MINIO_ENDPOINT` at another S3-compatible store or a maintained MinIO image.
- Redis and Kafka run without a password. In the Docker setup they are reachable only from the server itself and from the other containers; keep it that way if you change `docker-compose.yml`.

**Rate limiting**
- The per-minute limits estimate the last 60 seconds from two counters, one per clock minute, assuming the previous minute's requests were spread evenly (a sliding window counter). A short burst cannot go more than slightly over a limit. But a client that times its requests unusually can go over a limit in some 60-second spans, up to nearly twice, spread across the minute.

**Processing and webhooks**
- A correction covers the invoice header fields only; `dueDate` and line items can't be corrected yet.
- A webhook is retried 5 times with increasing delays. If every attempt fails, the failure is logged and the webhook is not sent again; there is no screen to see or resend failed webhooks. A client that missed one can read the document with `GET /api/v1/documents/{id}`.

**API**
- The API answers in JSON only. A request that accepts only another format (for example `Accept: application/xml`) can get a misleading error instead of `406 Not Acceptable`; send `Accept: application/json` or leave the header out.

Feedback is welcome.


## License

DocFlow API is proprietary software. The source code is publicly visible for portfolio and evaluation purposes only; using, copying, or distributing it requires a license from the author. See [LICENSE](LICENSE).

Third-party libraries bundled with the application are used under their own licenses (Apache-2.0, MIT, EPL-2.0, and others). The heading font, Source Serif 4, is bundled under the SIL Open Font License 1.1. For the full list, see [THIRD-PARTY-NOTICES.txt](THIRD-PARTY-NOTICES.txt).

PostgreSQL, Kafka, Redis, MinIO, and Zipkin are not part of this software. They run as separate containers pulled from their public images, and each is subject to its own license.
