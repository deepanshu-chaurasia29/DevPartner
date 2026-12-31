# DevPartner engineering practices

- Start with design. Before editing code, inspect the existing flow, define the use case, affected layers, data model, API contract, security boundary and verification plan. Record significant decisions in ARCHITECTURE.md. Keep design proportional to the change.
- Keep React and Spring Boot in separate projects. Preserve established API contracts unless a feature requires a coordinated change.
- Give every new class a short, plain-English comment above its annotations. For Java, use Javadoc. Explain the role or expand its acronym first, then use “Responsibility —” to describe what it does and how it connects to the caller or next step. Include records, interfaces, enums, nested types and tests. Keep comments current as responsibilities change.
- Use constructor injection and single-purpose classes. Controllers handle HTTP, services own business rules and transaction boundaries, DAOs coordinate persistence operations, and Spring Data repositories handle entity access. Use AOP for genuine cross-cutting concerns.
- Use JPA/Hibernate and PostgreSQL. Keep SQL and database connection details out of application code. Configure deployments externally and protect existing data.
- Never put secrets in source, documentation, logs, or browser bundles. Use the server's authenticated identity for account ownership.
- Exercise success, validation, access control and persistence paths with tests before calling a change complete.
- The learning journal is local and ignored by Git. Create the discussions folder and journal if they are missing from a new checkout. Keep runtime configuration and deployment scripts outside that folder.
- For every prompt in the DevPartner discussion, explain the work in chat and append a dated, timed note to `discussions/devpartner-discussions.md` using local time. Include questions, decisions, failed attempts and corrections as they come up. Preserve earlier entries and clearly label what was corrected or remains unverified. Summarize in simple English using a concrete example, relevant code and a diagram when helpful. Explain what we built or discussed, why and how it works.
