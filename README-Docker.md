# Run Miniflix with Docker

The Docker setup starts the React frontend, three Spring Boot services, and
three MySQL databases.

## Requirements

- Docker Desktop with Docker Compose

Java, Maven, Node.js, npm, and MySQL are not required on the host.

## Start

From this directory:

```powershell
Copy-Item .env.example .env
docker compose up --build
```

Open:

```text
http://localhost:3000
```

## Data persistence

Docker volumes persist:

- Users in `mysql-users-data`
- Subscriptions in `mysql-subscriptions-data`
- Content in `mysql-content-data`
- Uploaded videos in `content-videos`

## Ports

| Component | URL or port |
|---|---|
| React frontend | http://localhost:3000 |
| User service | http://localhost:8088 |
| Subscription service | http://localhost:8087 |
| Content service | http://localhost:8082 |
| User MySQL | localhost:3307 |
| Subscription MySQL | localhost:3308 |
| Content MySQL | localhost:3309 |

## Stop

```powershell
docker compose down
```

To delete all database and uploaded-video data:

```powershell
docker compose down -v
```
