# Spices Hub API

Spring Boot 4 / Java 17 REST API for the Spices Hub B2B ordering platform. Data lives in Cloud Firestore
(project `spiceshub-d8f87`). Clients: the Flutter vendor app (`spices_hub`) and the Angular admin panel
(`spicehub-admin`).

## Running locally

```bash
export AUTH_TOKEN_SECRET="$(openssl rand -base64 48)"
export FIREBASE_CONFIG_JSON="$(cat /path/to/service-account.json)"   # or GOOGLE_APPLICATION_CREDENTIALS=/path/to/file
./mvnw spring-boot:run
```

For local development only, you may instead put the key at `src/main/resources/serviceAccountKey.json`
(it is git-ignored). Never commit service-account keys.

## Configuration (environment variables)

| Variable | Required | Default | Purpose |
|---|---|---|---|
| `FIREBASE_CONFIG_JSON` | yes* | – | Service-account JSON contents. *Or set `GOOGLE_APPLICATION_CREDENTIALS`. |
| `AUTH_TOKEN_SECRET` | **yes in production** | random per boot | HMAC secret for API tokens, ≥ 32 chars. If unset, every restart logs everyone out. |
| `CORS_ALLOWED_ORIGINS` | no | `https://spicehubadmin.netlify.app,http://localhost:[*]` | Comma-separated browser origins (patterns allowed). Add the Flutter web origin if you deploy it. |
| `VENDOR_TOKEN_TTL_HOURS` | no | `168` | Vendor session length. |
| `ADMIN_TOKEN_TTL_HOURS` | no | `12` | Admin session length. |
| `ORDER_TAX_RATE` | no | `0.05` | Tax added at checkout. Must match what the app displays. |
| `PORT` | no | `8080` | HTTP port (Railway sets this). |

## Tests

```bash
./mvnw test
```

Tests mock Firebase, so no credentials are needed.

## Authentication & authorization

`POST /api/users/login` with `{"phonenumber","password"}` returns the user's profile plus a `token`.
Send it on every other request as `Authorization: Bearer <token>`.

* **Public:** `POST /api/users/login`, `POST /api/users/register`, `GET /api/products/all` (published products only).
* **Vendor:** only their own profile, cart, orders and checkout. Cart and checkout also require status `APPROVED`.
* **Admin** (`role: "ADMIN"` on the Firestore user document): everything, including unpublished products.

Passwords are stored as BCrypt hashes. Accounts that still have a legacy plain-text password are
upgraded automatically on their next successful login. Five failed logins for a phone number lock it for 15 minutes.

**Creating the first admin:** in the Firebase console, open `users/<uid>` for an existing account and set
`role` to `ADMIN` and `status` to `APPROVED`.

## API

All errors are `{"error": "message"}`. Money is in whole rupees.

| Method | Path | Who | Notes |
|---|---|---|---|
| POST | `/api/users/login` | public | → profile + `token` |
| POST | `/api/users/register` | public | `shopname, ownername, phonenumber, password (≥8), emailid?, gstnumber?`. 201, 409 if phone exists. New accounts are `PENDING`. |
| GET | `/api/users/profile/{uid}` | self/admin | |
| GET | `/api/users/check-status/{uid}` | self/admin | → `{"status"}` |
| GET | `/api/users/all` | admin | |
| PUT | `/api/users/update/{uid}` | self/admin | **Partial** update. Vendor: `shopname, ownername, emailid, gstnumber, image`. Admin also `status` (PENDING/APPROVED/REJECTED/INACTIVE), `creditlimit`. |
| DELETE | `/api/users/delete/{uid}` | admin | Also deletes the cart. |
| GET | `/api/products/all` | public | Admins also see drafts. |
| POST | `/api/products/add` | admin | Published products need valid variants `[{type, weight, price, minOrder}]`. |
| PUT | `/api/products/update/{id}` | admin | |
| DELETE | `/api/products/delete/{id}` | admin | |
| GET | `/api/cart/{uid}` | self/admin | |
| POST | `/api/cart/{uid}/add` | self | `{productId, selectedWeight, quantity}`. Price is taken from the product, never the client. |
| PUT | `/api/cart/{uid}/update` | self | `{productId, selectedWeight, quantity}`; 0 removes the line. |
| DELETE | `/api/cart/{uid}/clear` | self | |
| POST | `/api/orders/checkout/{uid}` | self | `{shippingAddress, paymentMethod: COD \| CREDIT_LIMIT}` → order with `subtotal, taxAmount, totalAmount`, and `remainingCreditLimit` for credit orders. |
| GET | `/api/orders/user/{uid}` | self/admin | |
| GET | `/api/orders` | admin | Newest first. |
| PATCH | `/api/orders/{orderId}/status?status=` | admin | PLACED → CONFIRMED → DELIVERED, or → CANCELLED. Cancelling a credit order refunds the credit. |

Checkout runs in a single Firestore transaction: it re-prices the cart from current product data,
checks and deducts credit, writes the order and empties the cart, so double-submits and concurrent orders
cannot overspend credit.

## Deploying (Railway)

Set `FIREBASE_CONFIG_JSON`, `AUTH_TOKEN_SECRET` and, if needed, `CORS_ALLOWED_ORIGINS`, then deploy.
Deploy this API together with the matching app and admin builds: older clients do not send tokens and
will get 401 responses.
