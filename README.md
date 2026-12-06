# CourtSlot

CourtSlot is a Spring Boot sports-facility booking application. Players can browse facilities, choose courts and one-hour time blocks, request bookings, and chat with owners. Owners can manage courts and approve or decline booking requests. Pending and approved requests reserve their time slots.

Java code is grouped by responsibility under `com.courtslot`: `api` for REST endpoints and API errors, `web` for page and media controllers, `domain` for JPA entities, `repository` for persistence access, `service` for business logic and image storage, `security` for JWT authentication, and `config` for application configuration and startup data migration.

## Run locally in IntelliJ

Reload the Maven project and run `CourtSlotApplication`. Set `APP_JWT_SECRET` in the run configuration to a random secret of at least 32 characters so API-backed website registration and login can issue access tokens. The local H2 database is stored under `data`. New accounts are created through registration; no sample accounts or bookings are loaded.

## Run with Docker Compose and PostgreSQL

Requires Docker Desktop with Compose. In PowerShell, set a strong JWT signing secret and start the services:

```powershell
$rng = [Security.Cryptography.RandomNumberGenerator]::Create()
$bytes = New-Object byte[] 32
$rng.GetBytes($bytes)
$env:APP_JWT_SECRET = [Convert]::ToBase64String($bytes)
$rng.Dispose()
docker compose up --build
```

Open `http://localhost:8080`. PostgreSQL data persists in the `postgres_data` Docker volume. The database is exposed only on this computer at `localhost:5432`, so an IDE database browser can connect with database `courtslot`, user `courtslot`, and the configured password. The included database password is for local development only; set `$env:DATABASE_PASSWORD` to a unique password before starting Compose if needed. Stop with `docker compose down`; to delete the database volume as well, run `docker compose down -v`.

## API v1

The REST API is rooted at `/api/v1`. Register or log in with JSON to receive a 12-hour bearer token:

```http
POST /api/v1/auth/register
Content-Type: application/json

{"email":"player@example.com","password":"a-long-password","role":"PLAYER"}
```

Use the returned `accessToken` in the `Authorization` header as a bearer token on protected requests. The API includes:

- `POST /auth/register`, `POST /auth/login`, and authenticated `GET /auth/me`
- `GET /facilities`, `GET /facilities/{id}`, and `GET /facilities/{id}/schedule?date=YYYY-MM-DD`
- `POST /facilities/{id}/bookings` with `{"date":"YYYY-MM-DD","slots":[{"courtId":1,"hour":9}]}`
- `GET /bookings/mine`
- `GET/POST /owner/facilities`, `POST /owner/facilities/{id}/courts`, and `DELETE /owner/courts/{id}`
- `GET /owner/bookings`, then `POST /owner/bookings/{id}/approve` or `/decline`
- `GET/POST /facilities/{id}/chat`; facility owners include a `player` query/body field to select a conversation
- `GET/PUT /account/profile`, `POST/DELETE /account/avatar`, and owner-only `POST /owner/facilities/{id}/images` (multipart `avatar` and/or multiple `previews` files), `DELETE /owner/facilities/{id}/avatar`, and `DELETE /owner/facilities/{id}/images/{imageId}`. The legacy `DELETE /owner/facilities/{id}/images?type=AVATAR|PREVIEW` route remains available.

Schedule slots report `AVAILABLE`, `PAST`, `BOOKED`, `OWN_PENDING`, or `OWN_APPROVED`.
Profiles include optional date of birth, gender, and an avatar. Each facility has one avatar and supports multiple preview/gallery images, shared across every court at that facility. Image uploads accept PNG/JPEG up to 20 MB per file; facility uploads allow up to 10 gallery images per request. Images are stored under `data/uploads` locally and in the `uploaded_images` Docker volume with Compose. Existing single-preview images are migrated into the gallery on startup.

The existing Thymeleaf website now calls these same API endpoints for registration, login, facility discovery, schedules, booking requests, owner management, approvals, and chat. It keeps the short-lived access token in browser session storage and clears it on logout or when the API reports it expired. Separate web clients can use the same endpoints; configure `CORS_ALLOWED_ORIGINS` as a comma-separated list of trusted browser origins for cross-origin browser clients.

The API is stateless and access tokens expire after 12 hours; clients should discard them on logout and ask the user to log in again after expiry.

This is a development foundation, not a production deployment recipe. Before serving real customers, configure production secrets and database credentials, HTTPS, backups, monitoring, rate limits, email verification, and a deployment-specific CORS policy.

## Mobile app

The Expo app is in `mobile/`. Start it after the CourtSlot backend is running:

```powershell
cd mobile
npm start
```

Use `npm run android`, `npm run ios`, or `npm run web` for a specific target. Set `EXPO_PUBLIC_API_URL` in `mobile/.env` for a device or custom backend address. The default Android emulator address is `http://10.0.2.2:8080/api/v1`; iOS simulator and web use `http://localhost:8080/api/v1`.
