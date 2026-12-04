# TeamForge: Employee Management ERP

A secured REST API backend for managing employees, departments, job roles, leave requests and attendance. Built with Spring Boot, Spring Security (JWT) and MySQL using a layered architecture, with role-based and data-level access control, validation, consistent error handling, pagination and business rules enforced in the service layer.

> **Status:** In active development. Phases 1 to 3 are complete. An approval workflow engine with an audit log is next. See the [Roadmap](#roadmap).

## Tech stack

| Area | Technology |
|---|---|
| Language | Java 21 |
| Framework | Spring Boot 4.1 (Spring Web, Spring Data JPA, Bean Validation) |
| Security | Spring Security, JWT (jjwt), BCrypt |
| Database | MySQL |
| ORM | Hibernate / JPA |
| API docs | springdoc-openapi (Swagger UI with JWT authorization) |
| Build tool | Maven |

## Features

- **Authentication**: login endpoint issuing signed, expiring JWTs. Passwords are stored only as BCrypt hashes.
- **Role-based access**: three roles (Admin, Manager, Employee) control which endpoints can be called.
- **Data-level access**: the same endpoint returns different data depending on who asks. Employees see only their own records, managers see their own and their direct reports', and admins see everything.
- **Employees**: CRUD with validation, unique email, manager hierarchy, search, department filter, sorting and pagination. Salaries are visible only to admins and to the employee themselves.
- **Departments and job roles**: CRUD with unique names. Job roles can define salary bands that employee salaries are validated against.
- **Leave requests**: apply, approve, reject and cancel, driven by a status state machine with overlap detection. Only an employee's direct manager (or an admin) can approve.
- **Attendance**: daily check-in and check-out with automatic hours calculation, one record per employee per day, and a check that blocks check-in during approved leave.
- **Consistent errors**: every failure returns clean JSON with a meaningful HTTP status (400, 401, 403, 404, 405, 409).
- **Data protection**: records with dependents can't be deleted, so history is never orphaned.

## Architecture

```
Client -> JWT filter -> Controller -> Service -> Repository -> MySQL
                            |            |
                           DTOs     business rules + AccessPolicy
```

| Layer | Responsibility |
|---|---|
| **Security** | JWT creation and validation, request filter, user loading, and the `AccessPolicy` class holding all ownership rules |
| **Controller** | Maps HTTP requests to service calls and returns status codes. No business logic. |
| **Service** | Business rules such as overlap checks, status transitions, salary bands and permission checks |
| **Repository** | Spring Data JPA interfaces and JPQL queries, including access-scoped list queries |
| **Entity** | JPA classes mapped to tables |
| **DTO** | Java records that define exactly what the API accepts and returns, so entities are never exposed |
| **Exception** | A global `@RestControllerAdvice` handler that turns exceptions into JSON errors |

### Data model

```mermaid
erDiagram
    DEPARTMENT ||--o{ EMPLOYEE : has
    JOB_ROLE ||--o{ EMPLOYEE : "assigned to"
    EMPLOYEE ||--o{ EMPLOYEE : manages
    EMPLOYEE ||--o{ LEAVE_REQUEST : requests
    EMPLOYEE ||--o{ ATTENDANCE : records
    EMPLOYEE |o--o| APP_USER : "has login"
```

### Project structure

```
src/main/java/com/erpProject/teamforge
├── config       security configuration, OpenAPI configuration, admin seeding
├── controller   REST endpoints
├── security     JWT service, authentication filter, user details, access policy
├── service      business logic
├── repository   data access
├── entity       JPA entities and enums
├── dto          request and response records
└── exception    custom exceptions and global handler
```

## Getting started

### Prerequisites
- Java 17 or newer (21 recommended)
- Maven (or use the included `mvnw` wrapper)
- MySQL 8 or newer

### 1. Clone the repository
```bash
git clone https://github.com/Prithviraj-Singh0268/Employee_CRUD.git
cd Employee_CRUD
```

### 2. Create the database
```sql
CREATE DATABASE teamforge;
```

### 3. Set environment variables
Secrets are never stored in the repository. Set these before running:

| Variable | Purpose |
|---|---|
| `DB_PASSWORD` | MySQL password |
| `JWT_SECRET` | Base64 signing key, at least 32 random bytes (generate with `openssl rand -base64 32`) |
| `ADMIN_PASSWORD` | Password for the initial admin account (8 or more characters) |

`DB_USERNAME` is optional and defaults to `root`. On first startup, if no users exist, an admin account (`admin@teamforge.com` by default) is created using `ADMIN_PASSWORD`.

### 4. Configuration
`src/main/resources/application.properties` reads those values:

```properties
spring.datasource.url=jdbc:mysql://localhost:3306/teamforge
spring.datasource.username=${DB_USERNAME:root}
spring.datasource.password=${DB_PASSWORD}

spring.jpa.hibernate.ddl-auto=update
spring.jpa.show-sql=true

app.jwt.secret=${JWT_SECRET}
app.jwt.expiration-ms=3600000

app.admin.username=admin@teamforge.com
app.admin.password=${ADMIN_PASSWORD:}
```

### 5. Run
```bash
./mvnw spring-boot:run
```
On Windows: `mvnw.cmd spring-boot:run`

The API starts at `http://localhost:8080`, and Hibernate creates the tables on first run.

### 6. Log in and explore
1. Open **Swagger UI** at `http://localhost:8080/swagger-ui.html`.
2. Call `POST /api/auth/login` with the admin username and password.
3. Copy the `token` value, click **Authorize** and paste it (without the word `Bearer`).
4. Every endpoint you try now sends the token automatically.

Raw OpenAPI JSON is at `/v3/api-docs`.

## Authentication and roles

```
POST /api/auth/login  ->  { token, tokenType, username, role, expiresInSeconds }
Authorization: Bearer <token>   (sent on every later request)
```

Tokens expire after one hour. The authentication filter reloads the user from the database on each request, so disabling an account or changing a role takes effect immediately.

### What each role can do

| Action | ADMIN | MANAGER | EMPLOYEE |
|---|---|---|---|
| Create login accounts | yes | no | no |
| Create, edit, delete employees, departments, job roles | yes | no | no |
| View employees | all, with salaries | self and direct reports (salary shown for self only) | self only |
| View leave and attendance | all | self and direct reports | self only |
| Create leave, check in and out | for anyone | for self | for self |
| Cancel leave | any | self and direct reports | self |
| Approve or reject leave | any | direct reports only, never their own | no |

Requests outside these rules return **403 Forbidden**. Requests without a valid token return **401 Unauthorized**.

## API reference

### Auth and users

| Method | Endpoint | Description | Access | Success |
|---|---|---|---|---|
| POST | `/api/auth/login` | Log in and receive a JWT | public | 200 |
| POST | `/api/users` | Create a login account (`MANAGER` and `EMPLOYEE` accounts must link to an employee via `employeeId`) | Admin | 201 |
| GET | `/api/users` | List accounts | Admin | 200 |
| GET | `/api/users/me` | The logged-in user's details | any logged-in user | 200 |

### Employees: `/api/employees`

| Method | Endpoint | Description | Access | Success |
|---|---|---|---|---|
| POST | `/api/employees` | Create an employee | Admin | 201 |
| GET | `/api/employees` | Paginated list with search, filter and sort (scoped to the caller) | any | 200 |
| GET | `/api/employees/{id}` | Get one employee | self, manager of, or Admin | 200 |
| PUT | `/api/employees/{id}` | Update an employee | Admin | 200 |
| DELETE | `/api/employees/{id}` | Delete (blocked if leave, attendance, a login account or direct reports exist) | Admin | 204 |

**List query parameters** (all optional):

| Parameter | Default | Description |
|---|---|---|
| `keyword` | none | Matches first name, last name or email (case-insensitive) |
| `departmentId` | none | Filter by department |
| `page` | 0 | Zero-based page number |
| `size` | 10 | Page size (1 to 100) |
| `sortBy` | `id` | One of `id`, `firstName`, `lastName`, `email`, `salary`, `hireDate` |
| `direction` | `asc` | `asc` or `desc` |

Sample request body (`managerId`, `jobRoleId` and `departmentId` are optional):
```json
{
  "firstName": "Asha",
  "lastName": "Verma",
  "email": "asha@company.com",
  "jobRoleId": 1,
  "salary": 60000,
  "hireDate": "2024-06-01",
  "departmentId": 1,
  "managerId": 3
}
```

### Departments: `/api/departments` and job roles: `/api/job-roles`

| Method | Endpoint | Description | Access | Success |
|---|---|---|---|---|
| POST | `/api/departments` or `/api/job-roles` | Create (job roles accept optional `minSalary` and `maxSalary`) | Admin | 201 |
| GET | same | List all | any logged-in user | 200 |
| GET | same, with `/{id}` | Get one | any logged-in user | 200 |
| PUT | same, with `/{id}` | Update | Admin | 200 |
| DELETE | same, with `/{id}` | Delete (blocked while employees still use it) | Admin | 204 |

### Leave requests: `/api/leave-requests`

| Method | Endpoint | Description | Success |
|---|---|---|---|
| POST | `/api/leave-requests` | Apply for leave (starts as `PENDING`) | 201 |
| GET | `/api/leave-requests` | Paginated list, filter by `employeeId` and `status` (scoped to the caller) | 200 |
| GET | `/api/leave-requests/{id}` | Get one | 200 |
| PATCH | `/api/leave-requests/{id}/approve` | `PENDING` to `APPROVED` (manager of the employee, or Admin) | 200 |
| PATCH | `/api/leave-requests/{id}/reject` | `PENDING` to `REJECTED` (manager of the employee, or Admin) | 200 |
| PATCH | `/api/leave-requests/{id}/cancel` | `PENDING` or `APPROVED` to `CANCELLED` | 200 |

Leave types: `ANNUAL`, `SICK`, `CASUAL`, `UNPAID`.

```
PENDING --approve--> APPROVED --cancel--> CANCELLED
   |                                          ^
   +-----reject-----> REJECTED                |
   +------------------cancel------------------+
```

### Attendance: `/api/attendance`

| Method | Endpoint | Description | Success |
|---|---|---|---|
| POST | `/api/attendance/check-in` | Start today's attendance (`{"employeeId": 1}`) | 201 |
| POST | `/api/attendance/check-out` | End today's attendance and calculate hours | 200 |
| GET | `/api/attendance` | Paginated history (scoped to the caller). Filters: `employeeId`, `from`, `to` (`YYYY-MM-DD`, default last 30 days) | 200 |
| GET | `/api/attendance/{id}` | Get one record | 200 |

## Business rules

| Area | Rule |
|---|---|
| Accounts | Usernames are unique, each employee has at most one account, and passwords are 8 to 72 characters |
| Employee | Email must be unique, including when updating |
| Employee | Salary must fall inside the job role's band, if the role has one |
| Employee | An employee can't be their own manager, and reporting lines can't form a cycle |
| Employee | Can't be deleted while leave, attendance, a login account or direct reports exist |
| Leave | End date can't be before start date, and start date can't be in the past |
| Leave | An employee can't have overlapping `PENDING` or `APPROVED` leave |
| Leave | Only valid status transitions are allowed, otherwise **409 Conflict** |
| Leave | A manager can approve only their direct reports' leave, never their own |
| Attendance | One record per employee per day (enforced in the service and by a database unique constraint) |
| Attendance | Check-out requires a check-in, and a second check-in or check-out is rejected |
| Attendance | Check-in is blocked while the employee is on approved leave |

## Error responses

All errors are JSON.

```json
{ "error": "Employee not found with id 99" }
```

Validation errors list each failing field:

```json
{ "email": "must be a well-formed email address", "firstName": "must not be blank" }
```

| Status | Meaning |
|---|---|
| 400 | Invalid input, failed validation, or a business rule was broken |
| 401 | Missing, invalid or expired token, or wrong login credentials |
| 403 | Logged in, but not allowed to do this |
| 404 | Resource or endpoint not found |
| 405 | HTTP method not supported for this URL |
| 409 | Valid request that conflicts with current state (for example approving an already-approved leave) |
| 500 | Unexpected server error (logged server-side, with no internals leaked to the client) |

## Design decisions

- **DTOs everywhere.** Entities never leave the service layer, so the API contract doesn't change when the database does.
- **Stateless JWT authentication.** No server-side sessions, and CSRF protection is disabled because tokens travel in a header, not a cookie.
- **Users reloaded on every request.** The role and enabled flag come from the database, not from the token, so permission changes apply immediately.
- **One access policy class.** All ownership rules live in `AccessPolicy` instead of being scattered across controllers, which keeps them readable and consistent.
- **Access scoping in the database.** List queries filter by viewer in JPQL, so pagination totals stay correct, which would not be true if results were filtered in Java after loading.
- **Least privilege.** Salaries are hidden from managers for anyone but themselves.
- **Enums stored as strings** (`@Enumerated(EnumType.STRING)`) so reordering an enum can't silently corrupt data.
- **Whitelisted sort fields and capped page sizes.** User-supplied sort columns are checked against an allowed set, and no endpoint can return unbounded data.
- **Leave history is never deleted.** Requests are cancelled by changing status, which keeps an audit-friendly record.

## Known limitations

- Tokens can't be revoked before they expire, and there are no refresh tokens yet.
- There are no password-change or account-disable endpoints yet.
- A manager sees direct reports only, not reports of reports.
- Schema changes rely on Hibernate's `ddl-auto=update`. Versioned migrations (Flyway) are planned.

## Roadmap

- [x] **Phase 1**: Employee and Department CRUD, validation, global exception handling, pagination, sorting, search, Swagger UI
- [x] **Phase 2**: Leave requests with a status workflow, attendance, job roles with salary bands
- [x] **Phase 3**: Spring Security with JWT authentication, three roles, and ownership-based access to data
- [ ] **Phase 4**: Audit log (who changed what, and when) and a configurable approval workflow engine
- [ ] **Phase 5**: Skills-based staffing (skills, proficiency levels, availability search)
- [ ] **Phase 6**: Frontend, automated tests, Docker, Flyway migrations and deployment

## Screenshots

_Swagger UI screenshot to be added here._

## Author

**Prithviraj Singh**
GitHub: [@Prithviraj-Singh0268](https://github.com/Prithviraj-Singh0268)
