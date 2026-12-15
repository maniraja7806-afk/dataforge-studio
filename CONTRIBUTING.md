# Contributing to DataForge Studio

Thank you for your interest in contributing to **DataForge Studio**!

## Development Prerequisites

- Java 21+ (Eclipse Temurin or equivalent JDK with `jpackage`)
- Apache Maven 3.9+
- WiX Toolset 3.14+ (only required when building the Windows `.exe` / `.msi` installer via `jpackage`)

## Getting Started

1. Fork the repository (`maniraja7806-afk/dataforge-studio`) and clone your fork.
2. Build and run all unit tests:
   ```powershell
   mvn clean test
   ```
3. Launch the application locally:
   ```powershell
   mvn javafx:run
   ```

## Coding & Security Standards

- **Parameterized Queries**: Always use `PreparedStatement` for user-supplied values in data operations.
- **No Plaintext Credentials**: Never persist unencrypted passwords in SQLite, JSON exports, or log output. Use `CredentialVault` and `CredentialMasker`.
- **Background Execution**: Keep JDBC calls and file I/O off the JavaFX Application Thread (`Platform.runLater` for UI updates).
- **Destructive Action Confirmation**: Any destructive DDL/DML (`DROP`, `TRUNCATE`, un-filtered `DELETE`/`UPDATE`, schema migrations, database restore) must require explicit user confirmation.
- **Test Coverage**: Add JUnit 5 tests using temporary databases (`@TempDir`) for any new database, parser, or import/export behavior.

## Pull Request Process

1. Create a feature branch from `main`.
2. Ensure `mvn test` passes with zero skipped or failing tests.
3. Update relevant documentation under `docs/` and `CHANGELOG.md`.
4. Submit a pull request describing your changes and verification steps.
