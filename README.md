# MCP Scaffold

[![CI](https://github.com/arvindand/mcp-scaffold/actions/workflows/ci.yml/badge.svg)](https://github.com/arvindand/mcp-scaffold/actions/workflows/ci.yml)
[![License](https://img.shields.io/badge/License-Apache%202.0-blue.svg)](https://opensource.org/licenses/Apache-2.0)
[![Maven Central](https://img.shields.io/maven-central/v/io.github.arvindand/mcp-scaffold-maven-plugin.svg)](https://central.sonatype.com/artifact/io.github.arvindand/mcp-scaffold-maven-plugin)
[![Java 21](https://img.shields.io/badge/Java-21-blue.svg)](https://openjdk.org/projects/jdk/21/)

## Turn your Spring Data repositories into AI-ready MCP tools

MCP Scaffold analyzes your existing Spring Boot application and generates `@McpTool`-annotated wrapper classes that expose your repositories and services to AI assistants via the [Model Context Protocol](https://modelcontextprotocol.io/).

## Documentation

| Guide | Description |
|-------|-------------|
| [Getting Started](docs/getting-started.md) | Step-by-step setup guide |
| [Configuration Reference](docs/configuration.md) | All YAML options explained |
| [How It Works](docs/how-it-works.md) | Architecture and internals |

## Why MCP Scaffold?

- **Zero manual annotation** — Works with your existing code, no changes required
- **Smart descriptions** — Auto-generated from Javadoc, method names, and entity metadata
- **Read-only hints** — Recognizes common Spring Data query conventions
- **Regeneratable** — Run again whenever your code changes

## Who Should Use This

MCP Scaffold is designed for:

- **Spring Boot + Spring Data JPA applications** wanting to expose data to AI assistants
- **Teams with existing repositories** that want quick MCP tool generation
- **Read-heavy query workloads** where AI assistants need database access

**Not currently supported:**

- MongoDB, R2DBC, or other non-JPA data layers
- Gradle projects (Maven only)
- Custom business logic synthesis

## Quick Start

Upgrading from 0.1.x? Run a clean build and check your generated tool list.
The [migration guide](docs/configuration.md#upgrading-from-01x) covers method selection and Spring AI 1.x.

### 1. Add the plugin and dependencies

```xml
<dependencies>
    <!-- Spring AI MCP Server, with the Spring AI 2.1 BOM from the setup guide -->
    <dependency>
        <groupId>org.springframework.ai</groupId>
        <artifactId>spring-ai-starter-mcp-server-webmvc</artifactId>
    </dependency>
</dependencies>

<build>
    <plugins>
        <plugin>
            <groupId>io.github.arvindand</groupId>
            <artifactId>mcp-scaffold-maven-plugin</artifactId>
            <version>0.2.0</version>
            <executions>
                <execution>
                    <goals>
                        <goal>generate</goal>
                    </goals>
                </execution>
            </executions>
        </plugin>
    </plugins>
</build>
```

### 2. Generate configuration

```bash
mvn mcp-scaffold:suggest
mv mcp-scaffold-suggested.yaml mcp-scaffold.yaml
```

### 3. Build

```bash
mvn compile
```

Your MCP tools are generated in `target/generated-sources/mcp` — ready for AI assistants to use!

**[Full setup guide →](docs/getting-started.md)**

## What Gets Generated?

Given this repository:

```java
@Repository
public interface OwnerRepository extends JpaRepository<Owner, Long> {
    /**
     * Find owners by last name (case-insensitive, partial match).
     */
    List<Owner> findByLastNameContainingIgnoreCase(String lastName);
}
```

MCP Scaffold generates:

```java
@Component
public class OwnerRepositoryMcpTools {

    @McpTool(
        name = "owner_find_by_last_name_containing_ignore_case",
        description = "Find owners by last name (case-insensitive, partial match). " +
                      "Returns Owner with: id, firstName, lastName, address, city, telephone. [Read-only]"
    )
    public List<Owner> findByLastNameContainingIgnoreCase(
        @McpToolParam(description = "The last name to search for", required = true) 
        String lastName
    ) {
        return ownerRepository.findByLastNameContainingIgnoreCase(lastName);
    }
}
```

The generated descriptions include:

- Javadoc comments
- Entity field information  
- Enum values for enum parameters
- Read-only markers

Read-only markers are hints for review, not guarantees about side effects. Service method names
alone do not qualify; for example, `getOrCreateCart` is not marked read-only. Review the
implementation before exposing it to an AI client.

**[See the petclinic example →](mcp-scaffold-examples/petclinic-mcp/)**

## Spring AI 2.x

Version 0.2.0 uses Spring AI’s built-in MCP annotations by default. The integration test
runs against Spring AI 2.1 and Spring Boot 4.2. You can still select the community annotations for Spring AI 1.x.
See [annotation configuration](docs/configuration.md#annotations) for both setups.

## Configuration

Create `mcp-scaffold.yaml` in your project root (or use `mvn mcp-scaffold:suggest` to generate one):

```yaml
mcp:
  scaffold:
    scan:
      packages:
        - com.example.repository
        - com.example.service
    filter:
      include-patterns:
        - "*Repository"
        - "*Service"
      exclude-methods:
        - flush
        - deleteAll
    descriptions:
      include-javadoc: true
      include-entity-fields: true
      include-enum-values: true
```

**[Full configuration reference →](docs/configuration.md)**

## Try It Out

The [Petclinic example](mcp-scaffold-examples/petclinic-mcp/) is a complete working demo you can run:

```bash
./mvnw clean install
./mvnw -pl mcp-scaffold-examples/petclinic-mcp spring-boot:run
```

Then connect Claude Desktop or any MCP client to `http://localhost:8080/mcp`.

**[Full example with testing instructions →](mcp-scaffold-examples/petclinic-mcp/README.md)**

## Requirements

| Component | Version | Notes |
|-----------|---------|-------|
| Java | 21+ | Required |
| Maven | 3.9.16+ | Gradle not yet supported |
| Spring Boot | 4.2.0 | PetClinic and STDIO test |
| Spring AI | 2.1.0 | Built-in MCP annotations |
| Legacy mcp-annotations | 0.9.0 | Explicit override, compile test only |

## Current Limitations

- **Maven only** — Gradle plugin support is planned
- **JPA repositories only** — MongoDB, R2DBC, custom DAOs not supported
- **No custom method synthesis** — Only wraps existing repository/service methods
- **Java 21+ only** — No Java 17 support currently

## Building from Source

```bash
git clone https://github.com/arvindand/mcp-scaffold.git
cd mcp-scaffold
./mvnw clean install
```

## Security Considerations

**Important:** Generated MCP tools provide direct access to your data layer.

- **No built-in authentication** — Tools bypass Spring Security by default
- By default the plugin generates tools only for recognized repository queries.
- To expose a service or other method, add its fully qualified name to
  [`filter.allow-methods`](docs/configuration.md#filter). Review every overload first.
- Review generated methods and enforce authentication and authorization in the application.
- Run a clean build when upgrading or removing tools to clear already compiled classes.

## License

Apache License 2.0 — see [LICENSE](LICENSE) for details.

---

**Author:** [Arvind Menon](https://github.com/arvindand)
