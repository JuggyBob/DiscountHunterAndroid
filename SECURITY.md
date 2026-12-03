# Security Policy

## Reporting a Vulnerability

**Do not report security vulnerabilities through public GitHub issues, pull requests, or discussions.**

If you discover a potential security vulnerability in Discount Hunter, please report it privately using **GitHub's Private Vulnerability Reporting** feature on the repository's **Security** tab (**Security → Advisories → Report a vulnerability**), once enabled on the repository.

If private vulnerability reporting is not yet enabled on the repository, please contact the maintainer (`@JuggyBob`) through an official private channel before opening any public issue or disclosing technical details.

## What to Include

To help evaluate a report effectively, please include as much of the following as available:

- A clear description of the vulnerability and its potential impact.
- Affected app version (`versionName` / commit SHA) and Android API level, if applicable.
- Step-by-step instructions or a minimal proof of concept to reproduce the issue.
- Suggested remediation or patch details, if known.

**Do not include** real API keys, tokens, keystores, passwords, or personal data in any report or screenshot.

## Scope & Security Boundaries

Discount Hunter is a client-side Android application that:

- Queries unauthenticated public storefront APIs for Steam, Epic Games Store, and GOG over HTTPS.
- Stores user preferences (DataStore), local cache, and wishlists (Room) only on the user's device.
- Does not ship backend secrets, user accounts, or private credentials in source control or compiled builds.

Please avoid automated scanning or abusive traffic against third-party storefront endpoints (Steam, Epic Games Store, GOG); vulnerabilities in third-party services should be reported directly to those respective vendors.

## Disclosure Guidelines

Please allow the maintainer reasonable time to investigate and address the issue before sharing details publicly. No specific response time or SLA is guaranteed, as this project is maintained on a best-effort basis.
