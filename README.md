# Inventory Management System — Backend

REST API for the Inventory Management System, built with Java 21, Spring Boot, Spring Security, Spring Data JPA, and PostgreSQL.

The React frontend is maintained separately:
[ inventory-management-frontend ](https://github.com/AymanAkartet/inventory-management-frontend)

For the full project overview, modules, architecture, and setup instructions, see the [main project README](https://github.com/AymanAkartet/inventory-management-frontend#readme).

## Technology Stack

- Java 21
- Spring Boot 4
- Spring Web MVC
- Spring Data JPA / Hibernate
- Spring Security
- Nimbus JOSE + JWT
- Jakarta Bean Validation
- PostgreSQL
- Apache POI for Excel reports
- Apache PDFBox for PDF reports
- Maven Wrapper

## Main API Areas

- Authentication
- Dashboard
- Products and categories
- Suppliers and customers
- Purchases and sales
- Stock movements
- Reports and exports
- User administration
- Company and personal settings

## Security

- Stateless JWT authentication.
- BCrypt password hashing.
- Role-based authorization: `ADMIN`, `MANAGER`, `STOCK_KEEPER`, and `VIEWER`.
- Public self-registration is disabled by default.
- Optional initial ADMIN provisioning through environment variables.
- CORS origins are configured centrally.

## Requirements

- Java 21
- PostgreSQL
- A database schema compatible with the current application entities

## Configuration

Copy `.env.example` as a reference for the required variable names, but note that **Spring Boot does not automatically load `.env` files in this project**.

Required launch variables:

| Variable | Purpose |
| --- | --- |
| `SPRING_DATASOURCE_URL` | PostgreSQL JDBC URL |
| `SPRING_DATASOURCE_USERNAME` | Least-privilege runtime database username |
| `SPRING_DATASOURCE_PASSWORD` | Runtime database password |
| `APP_JWT_SECRET` | Standard Base64 secret decoding to at least 32 bytes |

Optional settings include JWT issuer and expiry, allowed CORS origins, registration toggle, and one-time ADMIN bootstrap variables.

**Never commit real credentials or JWT secrets.** Do not use the PostgreSQL superuser or a migration account as the runtime datasource user.

Read the [Backend Runtime Setup Guide](docs/backend-runtime-setup.md) before configuring a local instance. It explains environment injection, database role boundaries, and administrator bootstrap.

## Run Locally

After PostgreSQL and the required environment variables are configured:

**Windows PowerShell**
```powershell
.\mvnw.cmd spring-boot:run
```

**macOS / Linux**
```bash
./mvnw spring-boot:run
```

The API uses port `8080` by default.

## Tests

**Windows**
```powershell
.\mvnw.cmd test
```

**macOS / Linux**
```bash
./mvnw test
```

## Database Safety

- Hibernate schema mode is set to `validate`; the application does not create or update the schema at startup.
- Database migrations and runtime grants are separate operational steps.
- See [settings-v1-dba-migration-runbook.md](docs/settings-v1-dba-migration-runbook.md) and [settings-v1-runtime-grants.sql](docs/settings-v1-runtime-grants.sql) for the documented DBA procedures.

## Related Repository

[React Frontend](https://github.com/AymanAkartet/inventory-management-frontend)
