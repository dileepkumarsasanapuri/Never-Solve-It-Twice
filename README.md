# NotAgain — Never Solve It Twice

An AI-powered engineering knowledge workspace that helps software teams investigate recurring issues, verify fixes, and preserve successful resolutions as reusable project knowledge.

NotAgain combines AI-assisted investigation with evidence-based verification and human-reviewed knowledge capture.

## Features

- User registration, login, refresh-token rotation, and logout.
- Organization and project management with role-based access.
- Issue creation and technical context tracking.
- Sarvam-powered issue investigation with structured findings.
- Project-scoped retrieval of approved engineering knowledge.
- Resolution recording and verification history.
- Reviewer permissions and protection against self-verification.
- Learning proposals created from successfully verified resolutions.
- Asynchronous knowledge indexing architecture.
- PostgreSQL and pgvector persistence.

## Technology stack

### Backend
- Java 21
- Spring Boot 3.5
- Spring Security and JWT
- Spring Data JPA
- PostgreSQL 17
- pgvector
- Flyway
- Maven

### Frontend
- Next.js 16
- React 19
- TypeScript
- Tailwind CSS
- Next.js Route Handlers as a backend-for-frontend (BFF)

### AI
- Sarvam 105B for structured issue investigation.
- EmbeddingGemma 2 for semantic knowledge embeddings.

## Architecture

The application uses a modular monolith architecture.

```text
Browser
   |
   v
Next.js Frontend
   |
   v
Next.js Route Handlers (BFF)
   |
   v
Spring Boot REST API
   |
   +---- PostgreSQL
   |       |
   |       +---- pgvector
   |       +---- Flyway migrations
   |
   +---- Sarvam AI
   |
   +---- Background workers
           |
           +---- Issue investigation
           +---- Knowledge indexing


PostgreSQL is the source of truth. Knowledge is scoped to projects. AI-generated findings are advisory; successful resolutions require verification, and learning proposals require human review before becoming approved reusable knowledge.
Prerequisites
Install the following:
- Git
- Java 21
- Docker Desktop with Docker Compose
- Node.js and npm
- A Sarvam API key for AI-powered investigation
Getting started
Clone the repository:
git clone https://github.com/dileepkumarsasanapuri/Never-Solve-It-Twice.git
cd Never-Solve-It-Twice


1. Configure environment variables
Create the repository-root environment file:
Copy-Item .env.example .env


Edit .env and configure the following values:
DB_PASSWORD=your_local_database_password
DB_URL=jdbc:postgresql://localhost:5432/never_solve_it_twice
DB_USERNAME=nst_app
JWT_SECRET=your_long_random_jwt_secret

AI_CHAT_ENABLED=true
AI_CHAT_PROVIDER=sarvam
AI_CHAT_BASE_URL=https://api.sarvam.ai/v2
AI_CHAT_API_KEY=your_sarvam_api_key
AI_CHAT_MODEL=sarvam-105b

AI_WORKER_ENABLED=true


Keep all credentials private. Never commit .env, API keys, JWT secrets, or production credentials.

For semantic knowledge indexing and approval, configure the embedding provider as well:
AI_EMBEDDING_ENABLED=true
AI_EMBEDDING_PROVIDER=your_configured_provider
AI_EMBEDDING_BASE_URL=your_embedding_endpoint
AI_EMBEDDING_API_KEY=your_embedding_api_key
AI_EMBEDDING_MODEL=embeddinggemma-2
AI_EMBEDDING_DIMENSIONS=768

KNOWLEDGE_WORKER_ENABLED=true


Use the embedding provider's supported endpoint and authentication configuration. Embedding dimensions must match the model output.

The application can be started without enabling AI or embeddings, but AI investigation and knowledge approval/indexing require their respective providers to be configured.
2. Start PostgreSQL
From the repository root:
docker compose up -d postgres


Check that the database is healthy:
docker compose ps


The database uses the pgvector/pgvector:0.8.7-pg17-trixie image. Flyway applies database migrations when the backend starts.
3. Start the backend
Open a terminal:
cd backend
.\mvnw.cmd spring-boot:run


The backend starts at:
http://localhost:8080


The backend reads the repository-root .env through its Spring configuration import.
4. Configure and start the frontend
Create frontend/.env.local:
BACKEND_API_URL=http://localhost:8080


Open another terminal:
cd frontend
npm ci
npm run dev


Open the application:
http://localhost:3000


For frontend validation:
npx tsc --noEmit
npm run lint


For a production frontend build:
npm run build


Trying the application
1. Open the frontend and register an account.
2. Log in.
3. Create an organization.
4. Create a project.
5. Add another user to the organization and project if you want to demonstrate reviewer workflows.
6. Create an issue with its technical description and context.
7. Request an AI investigation and review the generated report.
8. Record a resolution.
9. Submit the resolution for verification.
10. Use an eligible reviewer account to record verification evidence.
11. Demonstrate a failed verification followed by a successful verification.
12. Capture the successfully verified resolution as a learning proposal.
The author of a resolution cannot verify their own resolution. The reviewer must have the appropriate project review permission.
Important workflow states
Issue investigation
An investigation generates a structured report containing:
- Summary
- Probable root cause
- Contributing factors
- Investigation steps
- Suggested fixes
- Confidence estimate
- Retrieved evidence and applicability information
AI findings are advisory and should be independently evaluated.
Resolution verification
A resolution progresses through states such as:
RECORDED
   |
   v
PENDING_VERIFICATION
   |
   +----> VERIFIED
   |
   +----> VERIFICATION_FAILED


Verification records preserve the method, outcome, evidence summary, reference, and reviewer.
Learning lifecycle
Successfully verified resolutions can be captured as learning proposals.

A proposal begins in DRAFT. It must be submitted and reviewed before approval. Approval triggers asynchronous indexing when embedding services are configured.

The current frontend implements learning proposal creation. Dedicated proposal review and knowledge browsing screens are not yet exposed.
Security notes
- Access and refresh tokens are stored in HttpOnly cookies.
- Frontend API requests use a Next.js BFF rather than exposing backend tokens to browser JavaScript.
- Mutating requests use CSRF protection and Origin validation.
- Organization and project membership are enforced by the backend.
- Knowledge retrieval is project-scoped.
- Never commit environment files, API keys, JWT secrets, or database passwords.
Project status
NotAgain is an actively developed hackathon prototype.

The demonstrated workflows include authentication, organization and project management, issue investigation, resolution recording, verification, and learning proposal creation.

The application is currently intended to run locally. A public production deployment is not yet available.
Repository structure
Never-Solve-It-Twice/
├── backend/          # Spring Boot REST API
├── frontend/         # Next.js application
├── Design/           # Architecture and design documentation
├── Infrastructure/   # Infrastructure-related resources
├── compose.yaml      # PostgreSQL with pgvector
├── .env.example      # Environment template
└── README.md


License
Add the project's chosen license before redistributing the code.
