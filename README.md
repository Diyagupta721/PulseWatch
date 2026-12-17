
# PulseWatch — Website Uptime Monitoring Platform

PulseWatch is a full-stack website and API uptime monitoring platform built using Java 21, Spring Boot, MySQL, and WebSockets.

It monitors configured endpoints, detects downtime, tracks incidents, sends email alerts, and provides a live dashboard with uptime statistics and response-time history.

## Tech Stack

- Backend: Java 21, Spring Boot 3.3.4
- Database: MySQL 8, Spring Data JPA, Hibernate
- Frontend: HTML, CSS, JavaScript
- Real-time Updates: WebSockets
- Authentication: JWT
- HTTP Monitoring: Apache HttpClient 5
- Email Notifications: Spring Mail (SMTP)
- Build: Maven
- Containerization: Docker, Docker Compose

## Features

### Authentication
- User registration and login using JWT.
- Password hashing.
- User-specific monitors and dashboard data.

### Website and API Monitoring
- Create, edit, pause, resume, and delete monitors.
- Parallel HTTP checks.
- Detect downtime after three consecutive failed checks.
- Optional keyword verification.
- Track HTTP response times and monitoring results.
- URL validation to block unsafe destinations.

### Incident Management
- Automatically create incidents when a monitor goes DOWN.
- Automatically resolve incidents when a monitor recovers.
- Track incident history and downtime duration.

### Email Notifications
- DOWN alerts after confirmed failures.
- RECOVERED alerts when service is restored.
- SSL certificate expiry warnings.
- Test email functionality.
- HTML-formatted notification emails.

### Dashboard and Analytics
- Live dashboard updates using WebSockets.
- 24-hour response-time chart.
- 30-day uptime visualization.
- Incident history.
- Public status page.
- Daily aggregation of monitoring results.

### Security and Reliability
- JWT-based authentication.
- Password hashing.
- Per-IP API rate limiting.
- Unsafe URL protection.
- Validation of HTTP redirect destinations.
- Configurable environment variables for credentials.

## Project Structure

```text
pulsewatch/
├── src/
│   ├── main/
│   │   ├── java/com/pulsewatch/
│   │   └── resources/
│   │       ├── static/
│   │       └── application.properties
│   └── test/
├── loadtest/
├── Dockerfile
├── docker-compose.yml
├── .dockerignore
├── .env.example
├── .gitignore
├── pom.xml
└── README.md
```

## Run Locally

### Prerequisites

- Java 21
- Maven (or IntelliJ IDEA Maven integration)
- MySQL 8
- IntelliJ IDEA or another Java IDE

### 1. Clone the repository

```bash
git clone https://github.com/YOUR_USERNAME/PulseWatch.git
cd PulseWatch
```

Replace `YOUR_USERNAME` with your GitHub username.

### 2. Configure MySQL

Make sure MySQL is running.

The application uses the `pulsewatch` database.

Configure the following environment variables:

```text
DB_PASSWORD=your_mysql_password
JWT_SECRET=your_secure_random_secret
MAIL_USERNAME=your_gmail_address
MAIL_PASSWORD=your_gmail_app_password
```

Optional variables:

```text
DB_URL=jdbc:mysql://localhost:3306/pulsewatch
DB_USER=root
PORT=8080
RATE_LIMIT=1200
DASHBOARD_URL=http://localhost:8080
```

Do not commit actual passwords or JWT secrets to GitHub.

### 3. Start the application

Using Maven:

```bash
mvn spring-boot:run
```

Alternatively, run `PulseWatchApplication.java` from IntelliJ IDEA.

### 4. Open the dashboard

Visit:

http://localhost:8080

Register or log in, then add a website to monitor.

## Run with Docker Compose

### 1. Create an environment file

Copy `.env.example` to `.env`.

On Linux/macOS:

```bash
cp .env.example .env
```

On Windows PowerShell:

```powershell
Copy-Item .env.example .env
```

### 2. Configure credentials

Edit `.env` and replace the placeholder values with your own.

Never commit `.env` to GitHub.

### 3. Start containers

```bash
docker compose up -d --build
```

Docker Compose starts the MySQL database and the PulseWatch application.

Open:

http://localhost

The provided Compose configuration maps host port 80 to application port 8080.

## Build and Test

Run automated tests:

```bash
mvn test
```

Build an executable JAR:

```bash
mvn clean package
```

Expected artifact:

```text
target/pulsewatch-3.0.0.jar
```

Run the JAR after configuring the required environment variables:

```bash
java -jar target/pulsewatch-3.0.0.jar
```

## Load Testing

The project includes a k6 load-test script:

```bash
k6 run loadtest/k6.js
```

For controlled local testing, the rate limit can be increased using:

```text
RATE_LIMIT=1000000
```

A potential performance target is p95 response time below 500 ms. This is a target, not a claim of measured production performance.

## Configuration

| Variable | Purpose |
|----------|---------|
| DB_URL | MySQL JDBC connection URL |
| DB_USER | MySQL username |
| DB_PASSWORD | MySQL password |
| JWT_SECRET | Secret used to sign JWT tokens |
| MAIL_USERNAME | SMTP email account |
| MAIL_PASSWORD | SMTP application password |
| DASHBOARD_URL | Base URL for links in email alerts |
| PORT | Application server port |
| RATE_LIMIT | API rate limit |
| DDL_AUTO | Hibernate schema-management setting |

For production, configure persistent credentials and a properly managed database.

## Deployment Considerations

PulseWatch can be containerized using the included Dockerfile and Docker Compose configuration.

Before deploying publicly:

- Configure environment variables securely.
- Use HTTPS through a reverse proxy or hosting platform.
- Configure a persistent MySQL database.
- Restrict database access.
- Configure backups.
- Set a stable JWT secret.
- Review database schema migration settings.
- Verify outbound HTTP monitoring and SMTP connectivity.

Cloud hosting may incur charges depending on the provider and account eligibility.

## Known Limitations

- POST monitors send an empty request body; custom request headers and bodies are not supported.
- HTTP redirects are manually checked against unsafe-address rules.
- DNS rebinding is not completely prevented if DNS answers change between validation and connection.
- The provided Docker Compose setup is intended as a starting point for local or single-server deployment and requires additional hardening for public production use.

## Author

Developed as a Java and Spring Boot full-stack project.
