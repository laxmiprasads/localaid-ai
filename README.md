# LocalAid AI

**AI-Powered Local Utility Disruption & Resource Coordination Platform** (v1: Water Supply Disruptions)

## Tech Stack
- **Frontend:** Angular 21 + plain CSS + Leaflet / OpenStreetMap (`http://localhost:4200`)
- **Backend:** Java 21 + Spring Boot 3.4 + Spring Security (JWT + BCrypt) (`http://localhost:8080`)
- **Database:** MySQL 8 (`localhost:3306`)
- **AI Service:** Python 3.12 + FastAPI + LangGraph + Google Gemini API (`http://localhost:8000`)

## Monorepo Layout
- `frontend/` — Angular SPA for Resident, Resource Provider, and Administrator roles
- `backend/` — Spring Boot REST API, system of record, and locked transactional allocation engine
- `ai-service/` — Stateless LangGraph + Gemini multi-agent decision-support microservice
- `database/` — MySQL 8.0 schema (`database/schema.sql`)

## Multi-Agent LangGraph Architecture (6 Agents)
1. **Report Intake Graph (`POST /api/v1/intake/analyze`):**
   - `Incident Reporting Agent` (normalizes title, severity, and contamination cues)
   - `Duplicate Detection Agent` (links corroborating reports to existing incidents while preserving raw reports)
   - `Demand Prediction Agent` (estimates daily liter demand with WHO-aligned bounds)
2. **Allocation & Coordination Graph (`POST /api/v1/coordination/plan`):**
   - `Resource Discovery Agent` (filters eligible supply and excludes unverified/borehole sources from contamination holds)
   - `Resource Matching Agent` (proposes capacity-safe pairings with reasoning)
   - `Coordination Agent` (synthesizes dispatch sequence, shortfall alerts, and safety notices)

---

## Local Setup & Runbook

### 1. Initialize MySQL Database
Run the schema script against your MySQL 8.0 instance:
```bash
mysql -u root -p < database/schema.sql
```

### 2. Configure Environment Variables
- Copy `backend/.env.example` to `backend/.env` (or export variables in your shell):
  - `DB_USERNAME`, `DB_PASSWORD`, `JWT_SECRET`, `INTERNAL_AI_KEY`
- Copy `ai-service/.env.example` to `ai-service/.env`:
  - `GEMINI_API_KEY=<your-google-ai-studio-key>`
  - `INTERNAL_AI_KEY=<must-match-backend-INTERNAL_AI_KEY>`

### 3. Start the 3 Services
1. **AI Service (Port 8000):**
   ```powershell
   cd ai-service
   .\.venv\Scripts\uvicorn app.main:app --host 0.0.0.0 --port 8000 --reload
   ```
2. **Spring Boot Backend (Port 8080):**
   ```powershell
   cd backend
   mvn spring-boot:run
   ```
   *(On first boot with `SEED_ENABLED=true`, demo accounts, 3 neighborhood incidents, 4 resident reports, and 3 water resources are seeded automatically.)*
3. **Angular Frontend (Port 4200):**
   ```powershell
   cd frontend
   npm start
   ```

---

## Hackathon Demo Accounts
Use the quick-fill buttons on the `/login` screen:
- **Resident:** `resident@localaid.dev` / `Resident@123`
- **Resource Provider:** `provider@localaid.dev` / `Provider@123`
- **Administrator:** `admin@localaid.dev` / `Admin@1234`

## Running All Automated Tests
- **Backend (Spring Boot + H2):** `mvn -f backend/pom.xml test`
- **AI Service (LangGraph + FastAPI):** `ai-service/.venv/Scripts/python.exe -m pytest -c ai-service/pytest.ini ai-service/tests -v`
- **Frontend (Angular + Vitest):** `npm --prefix frontend run build && npm --prefix frontend run test -- --watch=false`
