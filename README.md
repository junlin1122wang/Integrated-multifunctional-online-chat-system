# Online Chat System

This repository is the local delivery version of a course-project IM system.

## Modules

- `backend`: Spring Boot 3 API, JWT auth, STOMP/WebSocket, file upload, admin moderation, Swagger
- `web`: Vue 3 chat client
- `admin-web`: Vue 3 admin console
- `deploy`: Docker Compose and Nginx templates
- `docs`: delivery documents for requirements, design, testing, deployment, and packaging

## Verified Local Status

Verified in this workspace on `2026-05-31`:

```powershell
.\mvnw -pl backend test
cd web
npm run build
cd ..\admin-web
npm run build
```

The current local-complete boundary excludes only:

- a real public deployment URL in `00-项目访问地址.txt`
- a real GitHub remote URL in `01-项目代码地址.txt`

## Local Run

### Backend

```powershell
.\mvnw -pl backend spring-boot:run
```

- API base: `http://localhost:8080`
- Swagger UI: `http://localhost:8080/swagger-ui.html`
- Default admin account: `admin` / `Admin123!`

### User Web

```powershell
cd web
npm install
npm run dev
```

- URL: `http://localhost:5173`

### Admin Web

```powershell
cd admin-web
npm install
npm run dev
```

- URL: `http://localhost:5174`

## Realtime Contract

- WebSocket endpoint: `/ws`
- STOMP inbound: `/app/messages.send`, `/app/messages.read`, `/app/messages.recall`
- Conversation broadcast: `/topic/conversation.{id}`
- Presence broadcast: `/topic/presence`
- User queue: `/user/queue/events`

## Feature Summary

- Auth, profile update, avatar upload
- Friend requests, friend groups, remarks, move, block/unblock, delete
- Private chat and group chat
- Group create, invite, kick, mute, notice update
- Text, emoji, image, file, and audio messaging
- Delivery/read state, recall, mention notifications, online status
- Message history filter, pagination, and TXT/JSON/HTML export
- Admin moderation for users, messages, groups, and audit logs

## Document Index

- [Requirements](docs/requirements/requirements.md)
- [System Design](docs/design/system-design.md)
- [Database Design](docs/design/database-design.md)
- [API Design](docs/design/api-design.md)
- [Deployment Guide](docs/deployment/deployment-guide.md)
- [Test Cases](docs/testing/test-cases.md)
- [Delivery Checklist](docs/delivery/delivery-checklist.md)

## External Placeholders

- `00-项目访问地址.txt`
- `01-项目代码地址.txt`

Fill these only after the external server and repository actually exist.
