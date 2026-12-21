# Krikbuzz Live

A real-time cricket match centre with AI commentary, predictions and fan chat.

## Stack
React (Vite), Java 17+ with Spring Boot, WebSockets, PostgreSQL.

## Run the backend
1. Copy `backend/.env.example` to `backend/.env` and fill in the values.
2. In `backend`, run `mvn spring-boot:run`. The tables are created on startup.
3. Open http://localhost:8080/api/health

## Test
In `backend`, run `mvn test`. Tests use the database in `.env` and delete the user they create.

## Progress
- [x] Step 1: database schema, auth, roles
