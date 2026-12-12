# Changelog

## 0.2.0 - 2026-12-12

**Breaking changes.** Run `mvn clean verify` and check which tools your server exposes after upgrading. If you generate outside `target`, back up the old output first and move it out of the source tree. See the [migration guide](https://github.com/arvindand/mcp-scaffold/blob/v0.2.0/docs/configuration.md#upgrading-from-01x).

- The plugin generates recognized repository queries by default. Use `filter.allow-methods` to opt in to other methods. Check every overload. Omitted filter settings now inherit the defaults.
- Spring AI 2.x annotations are the default. For Spring AI 1.x, select the legacy annotation package explicitly.
- Generation tracks obsolete sources. Each execution needs its own output directory. The build stops if old compiled wrappers would still be packaged.
- The example builds with Spring Boot 4.2 and Spring AI 2.1. Publication to Maven Central includes the parent, core and Maven plugin only.

## 0.1.5 - 2026-10-31

- Document Spring AI 2.x annotation configuration using the existing extension points, retaining legacy defaults.
- Add an integration fixture that generates and compiles a Boot 4.1.2 / Spring AI 2.0.2 application, then discovers and calls its generated tool over MCP STDIO.
- Retain the legacy annotation compilation fixture.
