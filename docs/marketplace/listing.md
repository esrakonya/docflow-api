<!--
Text for the marketplace item page (CodeCanyon, Codester). Copy each part into the field of
the same name. The screenshots are uploaded to the marketplace separately; the image links
below are for reading this file in the repository.

MarketplaceListingTest checks the figures here against the code: when a limit changes, the
test fails until this file says the same. This folder is left out of the buyer package.
-->

# Item title

DocFlow API: AI Invoice Data Extraction REST API with Billing and Dashboards (Spring Boot)

# Short description

A self-hosted REST API that reads invoices (PDF, PNG, JPEG) with Anthropic Claude or Google Gemini and returns the vendor, invoice number, dates, totals, tax and line items as JSON. It comes with API keys, plan quotas, Stripe billing, a client dashboard and an admin review panel.

# Description

Demo video (80 seconds): https://youtu.be/pZGzy9sr5ls

## What it does

Your system uploads an invoice to the API. DocFlow API stores the file, has an AI model read it in the background, checks the result, and gives you structured data:

- Vendor name, invoice number, invoice date and due date
- Currency, total amount and tax amount
- Line items: description, quantity, unit price and line total
- A confidence score

You get the result by asking the API for the document, or by a signed webhook to your own URL as soon as processing finishes.

The result is checked before it is accepted. When the confidence is low, the vendor name is missing, or the total does not match the line items plus tax, the document is marked **Needs review** and the reasons are listed. An admin opens it in the admin panel, corrects the values and saves. Your system then receives a second webhook with the corrected data.

![Admin panel invoice marked Needs review: the printed total does not match the line items plus tax](../images/admin-document-review.png)

![Invoice details in the admin panel: summary, line items, confidence and a correction form](../images/admin-document-detail.png)

## Who it is for

- Developers who need invoice data extraction in their own product and want the source code, not a per-page subscription to a hosted service
- Teams building an internal tool for accounts payable or bookkeeping
- Anyone who wants a working starting point for a paid API: API keys, quotas, rate limits and Stripe billing are already built

## Features

**Extraction**
- AI extraction from PDF, PNG and JPEG files. The file type is detected from the file content, not from its name
- Choose Anthropic Claude or Google Gemini with one setting
- Processing runs in the background over Kafka, with automatic retries and a dead-letter topic for documents that still fail
- Single and batch upload
- A review step for results that fail a check, with a correction form in the admin panel

**For your customers (the API's clients)**
- API key authentication; a client can hold several labeled keys, rotate them and revoke them one by one. The last active key cannot be revoked by mistake
- Webhooks signed with HMAC-SHA256 and retried with increasing delays. Webhook URLs pointing at private networks or cloud metadata addresses are refused
- A client dashboard in the browser: usage this month, API keys, and billing
- Every API error is answered with the same JSON body and a stable error code

**Plans, quotas and billing**
- Three plans with a monthly document quota, a per-minute upload limit, and a per-minute limit for every other API call (polling for results never uses up uploads):

| Plan | Documents per month | Uploads per minute | Other API calls per minute |
|---|---|---|---|
| FREE | 100 | 5 | 60 |
| PRO | 1,000 | 60 | 600 |
| ENTERPRISE | 10,000 | 500 | 3,000 |

- Rate limit headers on every API call and quota headers on every upload (`X-RateLimit-*`, `Retry-After`, `X-Quota-*`)
- Stripe Checkout for upgrades and the Stripe Customer Portal for changing or cancelling a subscription. Stripe webhooks keep each client's plan in sync, even when events arrive out of order
- Billing is optional: without Stripe keys the app runs and the paid plans are shown as not available

**Operations**
- Docker Compose setup for the app, PostgreSQL, Kafka, Redis, MinIO and Zipkin
- Only the app is reachable from the network: the database, Kafka, Redis and MinIO stay on the server itself, and their passwords come from your `.env`
- The app refuses to start with a missing or example secret and lists every wrong setting at once
- File storage on MinIO (S3-compatible) or local disk, with a nightly cleanup of old uploads
- A health endpoint for Docker and load balancers, request tracing with Zipkin, and Swagger UI behind the admin login
- An admin panel with its own login and a limit on failed login attempts

![Admin panel list of uploaded documents with status and a "Needs review" filter](../images/admin-documents.png)

![Client dashboard usage overview: plan, documents used this month, remaining and monthly limit](../images/dashboard-usage.png)

![Client dashboard API keys page: create, list and revoke keys](../images/dashboard-keys.png)

![Client dashboard billing page: current plan and upgrade options](../images/dashboard-billing.png)

The companies and invoices in the screenshots are made up. The invoices were uploaded through the API and read by the real extraction pipeline; the numbers on the screens are what it extracted.

## Supported files

- File types: PNG, JPEG, PDF
- Size limits: 10 MB per file, 50 MB per request

## Requirements

- Docker and Docker Compose. The app is built inside a container, so you do not need Java installed to run it
- An API key from Anthropic or Google Gemini. AI usage is billed to you by that provider, at their prices
- A Stripe account only if you want to sell plans (test mode works for trying it out)
- For development without Docker: Java 21

## Technology

Java 21, Spring Boot 3.5, Spring Security, Spring AI, PostgreSQL with Flyway migrations, Apache Kafka, Redis, MinIO, Thymeleaf, springdoc-openapi (Swagger UI), Stripe Java SDK. The code is covered by automated tests that run against real PostgreSQL, Kafka and Redis containers (Testcontainers).

## What you get

- The full source code
- `docker-compose.yml`, `Dockerfile` and an `.env.example` with every setting
- Documentation: an install guide, every setting, the API with request and response examples, webhooks, billing and the admin panel. It is included as a README and as an HTML page you can read offline
- `CHANGELOG.md` and the list of third-party licenses

## Good to know

These are known limits of version 1.0.0, so you can plan around them. The documentation lists them all.

- There is one admin account; there are no admin roles
- A correction covers the invoice header fields; line items and the due date cannot be corrected yet
- Uploaded files are checked for type and size, but not scanned for viruses
- A webhook that fails every retry is logged, but there is no screen to resend it; the client can still read the document through the API

# Tags

invoice, data extraction, ai, claude, gemini, spring boot, java, rest api, saas, stripe, webhook, kafka, document processing
