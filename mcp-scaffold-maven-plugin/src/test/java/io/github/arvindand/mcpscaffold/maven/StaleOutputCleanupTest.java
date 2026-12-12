/*
 * Copyright 2025 arvindand
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package io.github.arvindand.mcpscaffold.maven;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;

import org.apache.maven.project.MavenProject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class StaleOutputCleanupTest {
  @TempDir Path tempDir;

  private Path sources;
  private Path output;
  private McpScaffoldMojo mojo;

  @BeforeEach
  void setUp() throws Exception {
    sources = tempDir.resolve("src");
    output = tempDir.resolve("generated");
    Path pkg = sources.resolve("com/example");
    Files.createDirectories(pkg);
    Files.writeString(
        pkg.resolve("CartRepository.java"),
        """
        package com.example;
        import org.springframework.stereotype.Repository;
        @Repository
        public interface CartRepository {
          String findByName(String name);
        }
        """);
    writeService();
    Path config = tempDir.resolve("mcp-scaffold.yaml");
    Files.writeString(
        config,
        """
        mcp:
          scaffold:
            scan:
              packages: [com.example]
            filter:
              allow-methods: ["com.example.CartService#getOrCreateCart"]
        """);
    MavenProject project = new MavenProject();
    project.addCompileSourceRoot(sources.toString());
    mojo = new McpScaffoldMojo();
    setField("project", project);
    setField("configFile", config.toFile());
    setField("outputDirectory", output.toFile());
  }

  @Test
  void removesObsoletePluginOwnedFileAndKeepsOthers() throws Exception {
    Path unrelated = output.resolve("com/example/mcp/Handwritten.java");
    mojo.execute();
    Files.writeString(unrelated, "class Handwritten {}");
    Path service = output.resolve("com/example/mcp/CartServiceMcpTools.java");
    Path repository = output.resolve("com/example/mcp/CartRepositoryMcpTools.java");
    assertThat(service).exists();

    Files.delete(sources.resolve("com/example/CartService.java"));
    mojo.execute();

    assertThat(service).doesNotExist();
    assertThat(repository).exists();
    assertThat(unrelated).exists();
  }

  @Test
  void keepsObsoleteFileEditedByUser() throws Exception {
    mojo.execute();
    Path service = output.resolve("com/example/mcp/CartServiceMcpTools.java");
    Files.writeString(service, Files.readString(service) + "\n// my edit\n");

    Files.delete(sources.resolve("com/example/CartService.java"));
    mojo.execute();

    assertThat(service).exists();
  }

  @Test
  void ignoresUnsafeManifestEntries() throws Exception {
    mojo.execute();
    Path outside = tempDir.resolve("outside.java");
    Files.writeString(outside, "class Outside {}");
    Path manifest = output.resolve(".mcp-scaffold-manifest");
    Files.writeString(
        manifest,
        Files.readString(manifest)
            + "../outside.java\t"
            + "0".repeat(64)
            + "\n"
            + "../generated\t"
            + "0".repeat(64)
            + "\n");

    mojo.execute();

    assertThat(outside).exists();
    assertThat(output).isDirectory();
  }

  @Test
  void removesTheLastToolWhenNothingIsOptedIn() throws Exception {
    mojo.execute();
    Files.writeString(
        tempDir.resolve("mcp-scaffold.yaml"),
        "mcp:\n  scaffold:\n    scan:\n      packages: [com.example]\n");
    Files.delete(sources.resolve("com/example/CartRepository.java"));
    mojo.execute();
    assertThat(output.resolve("com/example/mcp/CartServiceMcpTools.java")).doesNotExist();
    assertThat(output.resolve("com/example/mcp/CartRepositoryMcpTools.java")).doesNotExist();
  }

  @Test
  void keepsFilesBehindLinkedDirectories() throws Exception {
    mojo.execute();
    Path pkg = output.resolve("com/example/mcp");
    Path elsewhere = tempDir.resolve("elsewhere");
    Files.move(pkg, elsewhere);
    Files.createSymbolicLink(pkg, elsewhere);
    Files.delete(sources.resolve("com/example/CartRepository.java"));
    Files.delete(sources.resolve("com/example/CartService.java"));
    mojo.execute();
    assertThat(elsewhere.resolve("CartServiceMcpTools.java")).exists();
  }

  private void writeService() throws Exception {
    Files.writeString(
        sources.resolve("com/example/CartService.java"),
        """
        package com.example;
        import org.springframework.stereotype.Service;
        @Service
        public class CartService {
          public String getOrCreateCart() { return "created"; }
        }
        """);
  }

  private void setField(String name, Object value) throws Exception {
    Field field = McpScaffoldMojo.class.getDeclaredField(name);
    field.setAccessible(true);
    field.set(mojo, value);
  }
}
