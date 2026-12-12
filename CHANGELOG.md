# Changelog

## Unreleased

- Default to Spring AI 2.1 annotations. Existing 1.x projects can select community annotations explicitly.
- Require explicit opt-in for methods outside recognized repository queries. Review the migration notes in the configuration guide before upgrading.
- Remove obsolete generated sources when they still match the previous run's manifest.

## 0.1.5 - 2026-10-31

- Document Spring AI 2.x annotation configuration using the existing extension points, retaining legacy defaults.
- Add an integration fixture that generates and compiles a Boot 4.1.2 / Spring AI 2.0.2 application, then discovers and calls its generated tool over MCP STDIO.
- Retain the legacy annotation compilation fixture.
