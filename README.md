# Integrated Multi-Functional Online Chat Platform

This `/root` workspace is the full delivery package for a Web Programming course project. The main application source code lives in [`chat-system/`](chat-system/), while the surrounding folders contain requirement/design documents, process materials, packaging artifacts, and backup snapshots prepared for submission.

The project itself is a full-stack instant messaging platform with:

- private chat and group chat
- real-time messaging over STOMP/WebSocket
- voice/video call signaling
- friend and group management
- Moments-style social feed
- virtual wallet, transfer, and red-packet flows
- admin moderation tools
- Docker-based deployment templates

## Table of Contents

- [Workspace Overview](#workspace-overview)
- [Project Highlights](#project-highlights)
- [Architecture](#architecture)
- [Tech Stack](#tech-stack)
- [Repository Layout](#repository-layout)
- [Quick Start](#quick-start)
- [Default Accounts and Access Points](#default-accounts-and-access-points)
- [Environment Variables](#environment-variables)
- [API and Realtime Contract](#api-and-realtime-contract)
- [Testing and Verification](#testing-and-verification)
- [Documentation Index](#documentation-index)
- [Delivery Boundaries and Notes](#delivery-boundaries-and-notes)

## Workspace Overview

This workspace contains two layers of material:

1. The runnable software project in [`chat-system/`](chat-system/).
2. The course delivery package around it, including Chinese requirement/design notes, process records, packaged source archives, and backups.

If you only want to run or study the application, start in [`chat-system/`](chat-system/). If you are reviewing the full course submission, also check:

- [`02-需求与设计文档/`](02-需求与设计文档/) for requirement/design materials
- [`03-过程材料/`](03-过程材料/) for testing, deployment, and development process notes
- [`project_source.zip`](project_source.zip) for the packaged source archive
- [`chat-system-backup-20260606-195237/`](chat-system-backup-20260606-195237/) and its `.tar.gz` backup for a frozen snapshot

## Project Highlights

### 1. Core IM Features

- User registration and login with JWT authentication
- Profile editing, avatar upload, signature, and personal link fields
- Private chat and group chat in one unified client
- Text, emoji, image, file, audio, and system messages
- Message delivery/read state, recall, mentions, unread badges, and pinned conversations
- Conversation draft persistence with server-side draft endpoints
- Message search, filtered history loading, import, and TXT/JSON/HTML export
- Batch actions such as multi-select, merge forward, sequential forward, favorites, and delete

### 2. Social and Contact Features

- User search and friend request flows
- Friend groups, remark editing, move between groups, block/unblock, and delete
- Special-care contacts and presence-aware notification behavior
- Presence states such as `ONLINE`, `BUSY`, `AWAY`, `INVISIBLE`, `Q_ME`, and `DO_NOT_DISTURB`

### 3. Group Collaboration Features

- Group creation, invite, leave, transfer ownership, and disband
- Group join-request workflow with incoming and outgoing request tracking
- Group roles, nickname editing, mute, kick, notice update, and avatar update
- Daily group check-in
- Group polls with single-choice and multiple-choice voting
- Group essence messages
- AI-generated group chat summaries backed by DeepSeek

### 4. Moments-Style Social Feed

- Feed and profile timeline views
- Post creation with image uploads
- Draft save/restore for Moments
- Like and comment interactions
- Pin and delete for owned posts
- Audience filtering and per-user visibility windows
- Interaction notification list with read-state tracking

### 5. Wallet and Transactional Messaging

- Virtual wallet balance view
- Deposit and withdraw operations
- Ledger history
- Conversation-linked transfer messages
- Private and group red-packet flows
- Red-packet claim detail tracking, including claim list and "king" result for random distribution

### 6. Realtime Communication

- STOMP/WebSocket for live message send/read/recall events
- Presence broadcast
- User queue events
- Voice/video call invite/respond/signal/end flow over WebSocket
- WebRTC-oriented frontend handling for local/remote media streams

### 7. Admin Console

- Separate admin web application
- User moderation: disable/enable
- Message moderation: delete
- Group moderation: delete
- Audit log visibility
- Auto-created default admin account for first startup

## Architecture

```text
User Web (Vue 3) ----\
                      \
Admin Web (Vue 3) -----+---- REST + STOMP/WebSocket ---- Spring Boot Backend
                      /                                     |
Browser WebRTC ------/                                      |
                                                            +-- MySQL 8 (core persistence)
                                                            +-- Redis 7 (deployment-ready presence backend)
                                                            +-- Local upload storage
                                                            \-- DeepSeek API (optional, group summary only)
```

### Main Runtime Roles

- `backend`: business logic, auth, REST APIs, WebSocket endpoints, uploads, moderation, wallet flows
- `web`: end-user client for chat, groups, Moments, favorites, requests, interactions, and wallet
- `admin-web`: admin dashboard for moderation and audit tasks
- `deploy`: Docker Compose and Nginx reverse-proxy templates
- `docs`: English project documentation maintained alongside the source tree
- `artifacts`: verification screenshots and acceptance evidence produced during development

## Tech Stack

| Layer | Stack |
| --- | --- |
| Backend | Java 17, Spring Boot 3.3, Spring Security, Spring Data JPA, STOMP/WebSocket, Redis, MySQL, springdoc-openapi, JWT |
| User frontend | Vue 3, TypeScript, Vite, Pinia, Element Plus, Axios, STOMP.js |
| Admin frontend | Vue 3, TypeScript, Vite, Pinia, Element Plus, Axios |
| Deployment | Docker Compose, Nginx, MySQL 8.4, Redis 7.4, Node 22, Maven 3.9 / Eclipse Temurin 17 |
| Testing | Spring Boot Test, H2 for backend tests, frontend production builds, verification scripts, acceptance artifacts |

## Repository Layout

```text
/root
|-- README.md
|-- chat-system/
|   |-- backend/          # Spring Boot backend
|   |-- web/              # Vue 3 user client
|   |-- admin-web/        # Vue 3 admin console
|   |-- deploy/           # Docker Compose, Nginx, env templates
|   |-- docs/             # English requirements/design/deployment/testing docs
|   |-- artifacts/        # screenshots and acceptance outputs
|   `-- scripts/          # verification helpers
|-- 02-需求与设计文档/     # Chinese requirement/design materials
|-- 03-过程材料/          # Chinese process, testing, deployment, and communication records
|-- chat-system-backup-20260606-195237/
|-- chat-system-backup-20260606-195237.tar.gz
`-- project_source.zip
```

Inside [`chat-system/`](chat-system/), the most important entry points are:

- [`chat-system/backend/src/main/resources/application.yml`](chat-system/backend/src/main/resources/application.yml)
- [`chat-system/deploy/docker-compose.yml`](chat-system/deploy/docker-compose.yml)
- [`chat-system/web/src/router.ts`](chat-system/web/src/router.ts)
- [`chat-system/admin-web/src/router.ts`](chat-system/admin-web/src/router.ts)
- [`chat-system/docs/`](chat-system/docs/)

## Quick Start

### Option A: Run the Full Stack with Docker Compose

This is the easiest way to bring up the complete deployment-style stack.

```bash
cd /root/chat-system/deploy
cp .env.example .env
```

Edit `.env` and set at least:

- `MYSQL_ROOT_PASSWORD`
- `DB_PASSWORD`
- `JWT_SECRET`
- `APP_DOMAIN`
- `CORS_ALLOWED_ORIGINS`
- `DEEPSEEK_API_KEY` if you want AI group summaries

For local Docker testing, setting `APP_DOMAIN=localhost` is usually sufficient.

Then start the stack:

```bash
docker compose up -d --build
```

Published paths through Nginx:

- User web: `http://localhost/`
- Admin web: `http://localhost/admin/`
- Swagger UI: `http://localhost/swagger-ui.html`
- OpenAPI docs: `http://localhost/v3/api-docs`
- WebSocket endpoint: `ws://localhost/ws`

### Option B: Run Services Manually for Local Development

### Prerequisites

- Java 17
- Node.js 22 or another modern Node.js version compatible with Vite 8
- npm
- MySQL 8 for normal runtime
- Redis 7 only if you want the Redis-backed presence implementation

### 1. Start or prepare the database

Create a MySQL database named `im_platform`, or adjust the JDBC URL to match your environment.

### 2. Export backend environment variables

```bash
export DB_URL='jdbc:mysql://localhost:3306/im_platform?useUnicode=true&characterEncoding=UTF-8&serverTimezone=Asia/Shanghai'
export DB_USERNAME='root'
export DB_PASSWORD='your-password'
export JWT_SECRET='replace-this-with-a-long-random-secret'
export CORS_ALLOWED_ORIGINS='http://localhost:5173,http://localhost:5174'
export UPLOAD_ROOT='/root/chat-system/uploads'
export PRESENCE_BACKEND='local'
```

Notes:

- `PRESENCE_BACKEND=local` lets you skip Redis during local development.
- Backend tests use H2, but the normal application runtime is configured for MySQL unless you override it.
- If you want AI group summaries, also set `DEEPSEEK_API_KEY`.

### 3. Start the backend

```bash
cd /root/chat-system
./mvnw -pl backend spring-boot:run
```

Backend access points:

- API base: `http://localhost:8080`
- Swagger UI: `http://localhost:8080/swagger-ui.html`
- OpenAPI docs: `http://localhost:8080/v3/api-docs`
- WebSocket endpoint: `ws://localhost:8080/ws`

### 4. Start the user web app

```bash
cd /root/chat-system/web
npm install
npm run dev
```

The user web app runs at:

- `http://localhost:5173`

By default, it automatically targets `http://localhost:8080` when opened on the Vite dev port.

### 5. Start the admin web app

```bash
cd /root/chat-system/admin-web
npm install
npm run dev
```

The admin web app runs at:

- `http://localhost:5174`

It also auto-targets `http://localhost:8080` during local Vite development unless you explicitly set `VITE_API_BASE_URL`.

## Default Accounts and Access Points

The backend auto-creates an admin account at startup if it does not already exist:

- Username: `admin`
- Password: `Admin123!`

Regular users can be created through the registration page in the user web app.

Important:

- Change the admin password before any public deployment.
- Replace all development secrets and passwords in environment variables.

## Environment Variables

The most important runtime variables are:

| Variable | Purpose |
| --- | --- |
| `DB_URL` | JDBC connection string for MySQL |
| `DB_USERNAME` | Database username |
| `DB_PASSWORD` | Database password |
| `MYSQL_DATABASE` | Database name used by Docker Compose |
| `MYSQL_ROOT_PASSWORD` | Root password used by Docker Compose |
| `JWT_SECRET` | JWT signing secret |
| `SERVER_PORT` | Backend HTTP port, default `8080` |
| `UPLOAD_ROOT` | Local upload storage path |
| `CORS_ALLOWED_ORIGINS` | Allowed browser origins |
| `PRESENCE_BACKEND` | `local` or `redis` |
| `REDIS_HOST` | Redis hostname |
| `REDIS_PORT` | Redis port |
| `APP_DOMAIN` | Domain consumed by Nginx templates |
| `DEEPSEEK_BASE_URL` | Optional override for DeepSeek API base URL |
| `DEEPSEEK_API_KEY` | Required only for AI-generated group summaries |
| `DEEPSEEK_MODEL` | DeepSeek model name |

Recommended deployment practice:

- never reuse development secrets in production
- set `JWT_SECRET` explicitly
- rotate database credentials
- restrict `CORS_ALLOWED_ORIGINS` to real frontend domains only

## API and Realtime Contract

### REST Namespaces

- `/api/auth`
- `/api/users`
- `/api/friends`
- `/api/groups`
- `/api/conversations`
- `/api/messages`
- `/api/files`
- `/api/moments`
- `/api/wallet`
- `/api/admin`

### Representative REST Capabilities

- auth: register, login
- users: current profile, profile update, user search
- friends: request/accept/reject/ignore, grouping, remark, special care, block/unblock
- groups: create, search, join requests, members, check-ins, polls, essences, summaries, governance actions
- conversations: list, mark read, pin, drafts
- messages: send, import, list, search, around-message view, recall, delete, clear conversation
- files: upload and retrieval
- moments: feed, draft, interactions, likes, comments, post pin/delete
- wallet: profile, ledgers, deposit, withdraw, transfers, red packets
- admin: users, messages, groups, logs, moderation actions

### WebSocket / STOMP Contract

- connect endpoint: `/ws`
- message send: `/app/messages.send`
- message read: `/app/messages.read`
- message recall: `/app/messages.recall`
- call invite: `/app/calls.invite`
- call respond: `/app/calls.respond`
- call signal: `/app/calls.signal`
- call end: `/app/calls.end`
- conversation broadcast: `/topic/conversation.{id}`
- presence broadcast: `/topic/presence`
- per-user queue: `/user/queue/events`

For detailed endpoint-level documentation, see [`chat-system/docs/design/api-design.md`](chat-system/docs/design/api-design.md).

## Testing and Verification

### Standard Verification Commands

```bash
cd /root/chat-system
./mvnw -pl backend test

cd /root/chat-system/web
npm install
npm run build

cd /root/chat-system/admin-web
npm install
npm run build
```

### What Is Covered

- backend integration tests for auth, profile, friends, groups, messages, moments, moderation, discovery, wallet-adjacent flows, and WebSocket services
- H2-backed test profile for backend tests
- frontend production builds for both web clients
- acceptance artifacts and screenshots under [`chat-system/artifacts/`](chat-system/artifacts/)
- verification helper scripts under [`chat-system/scripts/`](chat-system/scripts/)

Notable verification helpers:

- [`chat-system/scripts/verify_acceptance.py`](chat-system/scripts/verify_acceptance.py)
- [`chat-system/scripts/verify_feature_batch.py`](chat-system/scripts/verify_feature_batch.py)
- [`chat-system/scripts/verify_goal_acceptance.py`](chat-system/scripts/verify_goal_acceptance.py)
- [`chat-system/scripts/verify_scroll_layout.py`](chat-system/scripts/verify_scroll_layout.py)

## Documentation Index

### Source-Tree Documentation

- Requirements: [`chat-system/docs/requirements/requirements.md`](chat-system/docs/requirements/requirements.md)
- System design: [`chat-system/docs/design/system-design.md`](chat-system/docs/design/system-design.md)
- Database design: [`chat-system/docs/design/database-design.md`](chat-system/docs/design/database-design.md)
- API design: [`chat-system/docs/design/api-design.md`](chat-system/docs/design/api-design.md)
- Deployment guide: [`chat-system/docs/deployment/deployment-guide.md`](chat-system/docs/deployment/deployment-guide.md)
- Test cases: [`chat-system/docs/testing/test-cases.md`](chat-system/docs/testing/test-cases.md)
- Delivery checklist: [`chat-system/docs/delivery/delivery-checklist.md`](chat-system/docs/delivery/delivery-checklist.md)

### Course Delivery Materials at Workspace Root

- Requirement/design package: [`02-需求与设计文档/`](02-需求与设计文档/)
- Process materials: [`03-过程材料/`](03-过程材料/)
- Final report draft in Markdown: [`《集成多功能的在线聊天系统》系统分析及设计报告-最终稿.md`](《集成多功能的在线聊天系统》系统分析及设计报告-最终稿.md)

## Delivery Boundaries and Notes

This workspace intentionally separates what is complete locally from what still depends on real external infrastructure.

- [`chat-system/00-项目访问地址.txt`](chat-system/00-项目访问地址.txt) is still a placeholder until a real public deployment exists.
- [`chat-system/01-项目代码地址.txt`](chat-system/01-项目代码地址.txt) is still a placeholder until a real GitHub remote exists.
- Docker deployment templates are included, but a real public rollout still needs a server, a real domain/IP, TLS certificates, and production secrets.
- Redis is optional for local development when `PRESENCE_BACKEND=local`, but recommended for deployment.
- DeepSeek integration is optional; only the AI group-summary feature depends on it.
- No license file is currently present in this workspace.

## Suggested Review Path

If you are opening this delivery package for the first time, the fastest path is:

1. Read this file.
2. Open [`chat-system/`](chat-system/) and inspect the module layout.
3. Check [`chat-system/docs/design/system-design.md`](chat-system/docs/design/system-design.md) for architecture.
4. Run the stack with Docker Compose or start the backend plus two frontends manually.
5. Review [`chat-system/artifacts/`](chat-system/artifacts/) for verification evidence.
