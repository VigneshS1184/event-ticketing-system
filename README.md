# Event Ticket Booking System

A backend application for managing event discovery, seat reservations, bookings, and online payments.

Built with Java and Spring Boot, this project implements secure authentication, seat inventory management, concurrent booking protection, and Razorpay payment verification.

## Tech Stack

- **Language:** Java 21
- **Framework:** Spring Boot
- **Database:** PostgreSQL
- **ORM:** Spring Data JPA / Hibernate
- **Authentication:** Keycloak, Spring Security, JWT
- **Payment Gateway:** Razorpay
- **Build Tool:** Maven
- **Containerization:** Docker and Docker Compose
- **API Documentation:** OpenAPI / Swagger
- **Testing:** JUnit and Mockito

## Features

- User authentication and authorization using Keycloak and JWT.
- Create, view, update, and delete events.
- Automatic seat generation when events are created.
- Seat selection and temporary seat reservations.
- Booking creation with inventory validation.
- Concurrent booking protection using database pessimistic locking.
- Razorpay payment order creation and signature verification.
- Booking cancellation and automatic expiry of unpaid bookings.
- Automatic release of expired seats and restoration of ticket inventory.
- REST API documentation using OpenAPI and Swagger.
- Docker Compose setup for running the application and its dependencies.

## Prerequisites

Make sure you have the following installed:

- Java 21
- Docker Desktop
- Docker Compose
- Git

You will also need Razorpay test API credentials for testing payment integration.

## Configuration

The application uses environment variables to configure PostgreSQL, Razorpay, and Keycloak.

1. Copy `.env.example` to `.env`.
2. Update `.env` with your own credentials.

The following environment variables are required:

| Variable | Description |
|---|---|
| `EVENT_TICKETING_DB_PASSWORD` | PostgreSQL password |
| `RAZORPAY_KEY_ID` | Razorpay API key ID |
| `RAZORPAY_KEY_SECRET` | Razorpay API secret |
| `KEYCLOAK_ADMIN_USERNAME` | Keycloak admin username |
| `KEYCLOAK_ADMIN_PASSWORD` | Keycloak admin password |
| `JWT_AUDIENCE` | Expected JWT audience |

**Security:** Never commit your `.env` file or expose your credentials. Only `.env.example` with placeholder values should be pushed to GitHub.

## Running the Application

1. Make sure Docker Desktop is running.
2. Ensure your `.env` file is configured.
3. Build and start the application and its dependencies:

   ```bash
   docker compose up --build -d
   ```

4. Verify that all containers are running:

   ```bash
   docker compose ps
   ```

### Application URLs

| Service | URL |
|---|---|
| Spring Boot API | http://localhost:8080 |
| Swagger UI | http://localhost:8080/swagger-ui/index.html |
| OpenAPI Documentation | http://localhost:8080/v3/api-docs |
| Keycloak Admin Console | http://localhost:8393 |

### Stopping the Application

To stop and remove the running containers:

```bash
docker compose down
```

This removes the containers and network but preserves the PostgreSQL data volume.

To start the application again:

```bash
docker compose up -d
```

## Testing

The project includes unit and integration tests covering:

- Event and booking operations.
- Seat reservation and inventory management.
- Payment verification.
- Booking cancellation and expiry.
- Concurrent booking scenarios.
- Controller and service layer behavior.

### Run Tests

**Windows (PowerShell):**

```powershell
.\mvnw.cmd -Dspring.profiles.active=test test
```

**Linux / macOS:**

```bash
./mvnw -Dspring.profiles.active=test test
```

**Latest test results:** 113 tests passed, 0 failures, 0 errors.

## API Documentation

Interactive API documentation is available through Swagger UI:

http://localhost:8080/swagger-ui/index.html

### Events

| Method | Endpoint | Access |
|---|---|---|
| POST | `/events` | ADMIN |
| GET | `/events` | Public |
| GET | `/events/{id}` | Public |
| PUT | `/events/{id}` | ADMIN |
| DELETE | `/events/{id}` | ADMIN |

### Users

| Method | Endpoint | Access |
|---|---|---|
| GET | `/users` | ADMIN |
| GET | `/users/{id}` | ADMIN |
| GET | `/users/me` | Authenticated |
| PUT | `/users/me` | Authenticated |
| PUT | `/users/{id}` | ADMIN |
| DELETE | `/users/{id}` | ADMIN |

### Bookings

| Method | Endpoint | Access |
|---|---|---|
| POST | `/bookings` | Authenticated |
| GET | `/bookings` | Authenticated |
| GET | `/bookings/{id}` | Authenticated |
| PUT | `/bookings/{id}` | Authenticated |
| DELETE | `/bookings/{id}` | Authenticated |

### Payments

| Method | Endpoint | Access |
|---|---|---|
| POST | `/payments/{bookingId}/verify` | Authenticated |

**Note:** Replace `{id}` and `{bookingId}` with the corresponding resource IDs. Protected endpoints require a valid JWT access token.