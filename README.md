# AI Recruitment Platform

[![CI](https://github.com/MansiNataraj/resume-screener/actions/workflows/ci.yml/badge.svg)](https://github.com/MansiNataraj/resume-screener/actions/workflows/ci.yml)

A Spring Boot app for recruiters: create job descriptions, bulk-upload resumes, let AI screen and rank candidates, then review, report on and email them.

## Features
- AI screening of each resume against a job description (Spring AI + OpenAI), with scores and reasoning
- Human-in-the-loop decisions on top of the AI result
- Bulk upload processed by a concurrent worker pool, with batch progress tracking
- JWT authentication with per-resource ownership checks
- Ranking, PDF reports, candidate emails, caching and AOP audit logging

## Stack
Java 21, Spring Boot, Spring Security + JWT, Spring Data JPA, PostgreSQL, Spring AI, PDFBox, Spring Mail, Thymeleaf, JUnit 5 + Mockito

## Run it
Needs Java 21, PostgreSQL and an OpenAI key.

```bash
cp .env.example .env    # fill in DB, JWT secret, OpenAI key, mail settings
export $(grep -v '^#' .env | xargs)
./mvnw spring-boot:run
```
Run the tests with `./mvnw test`. They use an in-memory H2 database, so no external services are needed.

## Run with Docker
Starts the app, PostgreSQL and a local mail catcher (MailHog). Only an OpenAI key is needed.

```bash
export OPENAI_API_KEY=sk-...
docker compose up --build
```
Open http://localhost:8080. Candidate emails show up at http://localhost:8025.
