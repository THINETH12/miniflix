# Miniflix

Miniflix is a streaming-catalog prototype built with a React frontend and three
Spring Boot services. It demonstrates user management, content administration,
video-file handling, and subscription-plan management. It is a development and
learning project, not a production-ready streaming platform.

## What it does

- Lets users register and log in.
- Shows movie and series catalog screens, with search and informational pages.
- Provides admin screens to manage users, categories, content, and subscription
  plans.
- Provides REST APIs for users, categories, content, episodes, video files,
  plans, and subscriptions.
- Stores service data in separate MySQL databases.
- Can upload video files to the content service's configured storage.

Some catalog screens use static data and local images. The Watch action currently
redirects to a configured YouTube link; it is not a full streaming player.
Subscription records are managed by the service, but there is no payment
provider or billing lifecycle.

## Architecture

| Component | Technology | Container port | Host port |
|---|---|---:|---:|
| Frontend and API reverse proxy | React, Nginx | 80 | 3000 |
| User service | Spring Boot, Spring Security, JPA | 8088 | 8088 |
| Subscription service | Spring Boot, JPA | 8087 | 8087 |
| Content service | Spring Boot, JPA | 8082 | 8082 |
| User database | MySQL 8 | 3306 | 3307 |
| Subscription database | MySQL 8 | 3306 | 3308 |
| Content database | MySQL 8 | 3306 | 3309 |

Within Docker, each service connects to its database by the Compose service
name. The frontend is served at `http://localhost:3000` and proxies API requests
to the backend containers.

## Run with Docker

### Requirements

- Docker Desktop with Docker Compose enabled

Java, Maven, Node.js, npm, and MySQL do not need to be installed on the host.

### Start

From the project root in PowerShell:

```powershell
Copy-Item .env.example .env
docker compose up --build -d
```

Open [http://localhost:3000](http://localhost:3000).

The first build downloads base images and dependencies, so it can take a while.
Check service status and logs with:

```powershell
docker compose ps
docker compose logs -f
```

### Stop and restart

```powershell
docker compose down
docker compose up -d
```

Database and uploaded-video data is kept in named Docker volumes when you stop
the services. To remove the containers **and permanently delete that data**:

```powershell
docker compose down -v
```

## Configuration and data

`.env.example` contains development defaults. Copy it to `.env` before starting
and change the passwords for any environment beyond local testing. Do not commit
`.env`.

The Compose setup creates four persistent volumes:

- `mysql-users-data`
- `mysql-subscriptions-data`
- `mysql-content-data`
- `content-videos`

The SQL scripts under `mysql/` initialize empty databases when the MySQL
containers are created for the first time. MySQL only runs initialization
scripts for a new data directory; changing a script does not reset an existing
volume.

## Useful API paths

The service context paths are:

- User service: `/user-service1/users`
- Subscription service: `/subscription-service/plan` and
  `/subscription-service/subscription`
- Content service: `/content-service/api/content`, `/content-service/category`,
  `/content-service/episode`, and `/content-service/videos`

For example, the content list API is
`http://localhost:8082/content-service/api/content`; through the frontend proxy
it is `/content-service/api/content`.

## Current limitations

- Video playback, transcoding, adaptive streaming, DRM, and subscription-gated
  playback are not implemented.
- The user catalog is partly static and is not fully driven by the content API.
- There is no payment processing, automatic renewal, or expiration workflow.
- Google login is a placeholder and is not configured.
- The default development credentials are not suitable for deployment.
- The backend services and Compose setup are for local development; production
  deployment requires additional security, monitoring, backups, and operational
  configuration.

See [README-Docker.md](./README-Docker.md) for the shorter Docker quick-start.
