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

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import org.apache.maven.plugin.AbstractMojo;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugins.annotations.LifecyclePhase;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;
import org.apache.maven.plugins.annotations.ResolutionScope;
import org.apache.maven.project.MavenProject;

import com.squareup.javapoet.JavaFile;

import io.github.arvindand.mcpscaffold.analyzer.SourceAnalyzer;
import io.github.arvindand.mcpscaffold.config.ScaffoldConfig;
import io.github.arvindand.mcpscaffold.detector.ReadOnlyDetector;
import io.github.arvindand.mcpscaffold.generator.McpToolClassGenerator;
import io.github.arvindand.mcpscaffold.model.ComponentInfo;
import io.github.arvindand.mcpscaffold.model.MethodInfo;

/**
 * Maven plugin goal that generates @McpTool-annotated wrapper classes from Spring Data repositories
 * and service components.
 *
 * <p>Usage in pom.xml:
 *
 * <pre>{@code
 * <plugin>
 *     <groupId>io.github.arvindand</groupId>
 *     <artifactId>mcp-scaffold-maven-plugin</artifactId>
 *     <version>0.2.0</version>
 *     <executions>
 *         <execution>
 *             <goals>
 *                 <goal>generate</goal>
 *             </goals>
 *         </execution>
 *     </executions>
 * </plugin>
 * }</pre>
 *
 * @author Arvind Menon
 */
@Mojo(
    name = "generate",
    defaultPhase = LifecyclePhase.GENERATE_SOURCES,
    requiresDependencyResolution = ResolutionScope.COMPILE,
    threadSafe = true)
public class McpScaffoldMojo extends AbstractMojo {

  private static final String MANIFEST_NAME = ".mcp-scaffold-manifest";

  @Parameter(defaultValue = "${mojoExecution.executionId}", readonly = true)
  private String executionId = "default";

  /** The Maven project. */
  @Parameter(defaultValue = "${project}", readonly = true, required = true)
  private MavenProject project;

  /** Path to the mcp-scaffold.yaml configuration file. */
  @Parameter(
      property = "mcp.scaffold.configFile",
      defaultValue = "${project.basedir}/mcp-scaffold.yaml")
  private File configFile;

  /** Output directory for generated sources. */
  @Parameter(
      property = "mcp.scaffold.outputDirectory",
      defaultValue = "${project.build.directory}/generated-sources/mcp")
  private File outputDirectory;

  /** Skip generation if set to true. */
  @Parameter(property = "mcp.scaffold.skip", defaultValue = "false")
  private boolean skip;

  /** Fail the build if no components are found. */
  @Parameter(property = "mcp.scaffold.failOnEmpty", defaultValue = "false")
  private boolean failOnEmpty;

  @Override
  public void execute() throws MojoExecutionException {
    if (skip) {
      getLog().info("Skipping MCP scaffold generation");
      return;
    }

    ScaffoldConfig config = loadConfig();
    validateConfig(config);
    checkOutputOwnership();

    List<Path> sourceRoots = project.getCompileSourceRoots().stream().map(Path::of).toList();

    if (sourceRoots.isEmpty()) {
      getLog().warn("No source roots found in project");
      return;
    }

    getLog().info("Scanning source roots: " + sourceRoots);

    SourceAnalyzer analyzer = new SourceAnalyzer(sourceRoots);
    ReadOnlyDetector readOnlyDetector = new ReadOnlyDetector(config.readOnly());
    McpToolClassGenerator generator = new McpToolClassGenerator(config);

    int totalGenerated = 0;
    Map<String, String> written = new TreeMap<>();

    for (String pkg : config.scan().packages()) {
      getLog().info("Analyzing package: " + pkg);

      List<ComponentInfo> components = analyzer.analyzePackage(pkg, config.filter());

      for (ComponentInfo component : components) {
        if (processComponent(component, readOnlyDetector, generator, config, written)) {
          totalGenerated++;
        }
      }
    }

    if (totalGenerated == 0) {
      String message =
          "No MCP tool classes were generated. Check your configuration and source packages.";
      if (failOnEmpty) {
        throw new MojoExecutionException(message);
      } else {
        getLog().warn(message);
      }
    } else {
      // Add generated sources to compile path
      project.addCompileSourceRoot(outputDirectory.getAbsolutePath());
      getLog().info("Generated " + totalGenerated + " MCP tool class(es) in " + outputDirectory);
    }
    removeStaleFiles(written);
  }

  private String owner() {
    return "execution=" + executionId;
  }

  // Check before writing even the first wrapper. An older plugin did not track its outputs.
  private void checkOutputOwnership() throws MojoExecutionException {
    Path root = outputDirectory.toPath().toAbsolutePath().normalize();
    Path manifest = root.resolve(MANIFEST_NAME);
    try {
      if (Files.isSymbolicLink(root) || Files.isSymbolicLink(manifest)) {
        throw new MojoExecutionException("Use a dedicated, unlinked output directory: " + root);
      }
      if (!Files.exists(root)) return;
      var recorded = new TreeMap<String, String>();
      if (Files.exists(manifest)) {
        try (var reader = Files.newBufferedReader(manifest)) {
          if (!owner().equals(reader.readLine())) {
            throw new MojoExecutionException(
                "Use a separate output directory for each execution: " + root);
          }
          for (String line; (line = reader.readLine()) != null; ) {
            int tab = line.indexOf('\t');
            if (tab > 0) recorded.put(line.substring(0, tab), line.substring(tab + 1));
          }
        }
      }
      try (var paths = Files.walk(root)) {
        for (Path path :
            paths
                .filter(p -> p.toString().endsWith(".java"))
                .filter(p -> Files.isRegularFile(p, LinkOption.NOFOLLOW_LINKS))
                .toList()) {
          String relative = root.relativize(path).toString().replace(File.separatorChar, '/');
          if (recorded.containsKey(relative)) {
            if (!hash(path).equals(recorded.get(relative))) {
              throw new MojoExecutionException(
                  "Save your edits and clean the modified generated source: " + path);
            }
          } else if (generatedSource(path)) {
            throw new MojoExecutionException(
                "Untracked wrapper from a previous build. Run mvn clean or move the old output: "
                    + path);
          }
        }
      }
    } catch (IOException e) {
      throw new MojoExecutionException("Cannot check generated sources in " + root, e);
    }
  }

  private static boolean generatedSource(Path file) throws IOException {
    try (var reader = Files.newBufferedReader(file)) {
      String first = reader.readLine();
      return first != null && first.startsWith("// Generated by mcp-scaffold.");
    }
  }

  private void checkCompiledOutput(String relative) throws MojoExecutionException {
    String classes = project.getBuild().getOutputDirectory();
    if (classes == null) return;
    Path bytecode =
        Path.of(classes).resolve(relative.substring(0, relative.length() - 5) + ".class");
    if (Files.exists(bytecode)) {
      throw new MojoExecutionException(
          "An obsolete compiled wrapper remains. Run mvn clean before rebuilding: " + bytecode);
    }
  }

  /**
   * Deletes files recorded in the previous run's manifest that were not regenerated now. A file is
   * removed only if it is a regular, non-symlink .java file inside the output directory whose
   * content still matches the hash recorded when the plugin wrote it (i.e. not user-edited).
   */
  private void removeStaleFiles(Map<String, String> written) throws MojoExecutionException {
    Path root = outputDirectory.toPath().toAbsolutePath().normalize();
    Path manifest = root.resolve(MANIFEST_NAME);
    try {
      if (Files.isSymbolicLink(manifest) || Files.isSymbolicLink(root)) {
        throw new IOException("Refusing symbolic link in generated output");
      }
      if (Files.isRegularFile(manifest, LinkOption.NOFOLLOW_LINKS)) {
        for (String line : Files.readAllLines(manifest, StandardCharsets.UTF_8)) {
          int tab = line.indexOf('\t');
          if (tab <= 0) {
            continue;
          }
          String relative = line.substring(0, tab);
          String hash = line.substring(tab + 1);
          if (written.containsKey(relative) || !relative.endsWith(".java")) {
            continue;
          }
          Path candidate = root.resolve(relative).normalize();
          if (!candidate.startsWith(root)
              || !root.relativize(candidate)
                  .toString()
                  .replace(File.separatorChar, '/')
                  .equals(relative)
              || candidate.equals(root)) {
            continue;
          }
          checkCompiledOutput(relative);
          if (!Files.isRegularFile(candidate, LinkOption.NOFOLLOW_LINKS)) continue;
          if (!candidate.toRealPath().equals(root.toRealPath().resolve(relative))) {
            continue;
          }
          if (!generatedSource(candidate) || !hash.equals(hash(candidate))) {
            getLog().warn("Keeping obsolete file modified by user: " + candidate);
            continue;
          }
          Files.delete(candidate);
          getLog().info("Removed obsolete generated file: " + candidate);
        }
      }
      Files.createDirectories(root);
      List<String> lines = new ArrayList<>();
      lines.add(owner());
      written.forEach((path, hash) -> lines.add(path + "\t" + hash));
      Files.write(manifest, lines, StandardCharsets.UTF_8);
    } catch (IOException e) {
      throw new MojoExecutionException("Failed to clean up obsolete generated files", e);
    }
  }

  private static String hash(Path file) throws IOException {
    try {
      byte[] digest = MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(file));
      return HexFormat.of().formatHex(digest);
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }

  private ScaffoldConfig loadConfig() throws MojoExecutionException {
    if (configFile.exists()) {
      getLog().info("Loading configuration from: " + configFile);
      try {
        return ScaffoldConfig.fromYaml(configFile.toPath());
      } catch (IOException e) {
        throw new MojoExecutionException("Failed to load configuration from " + configFile, e);
      }
    } else {
      getLog().info("No configuration file found, using defaults");
      return ScaffoldConfig.defaults();
    }
  }

  private void validateConfig(ScaffoldConfig config) throws MojoExecutionException {
    if (config.scan().packages().isEmpty()) {
      throw new MojoExecutionException(
          "No packages configured for scanning. Add packages to mcp-scaffold.yaml or create the"
              + " configuration file.");
    }
  }

  private boolean processComponent(
      ComponentInfo component,
      ReadOnlyDetector readOnlyDetector,
      McpToolClassGenerator generator,
      ScaffoldConfig config,
      Map<String, String> written)
      throws MojoExecutionException {
    if (component.methods().isEmpty()) {
      getLog().debug("Skipping " + component.className() + " (no methods)");
      return false;
    }

    // Apply read-only detection
    ComponentInfo enhancedComponent = applyReadOnlyDetection(component, readOnlyDetector, config);
    if (enhancedComponent.methods().isEmpty()) return false;

    try {
      JavaFile javaFile = generator.generate(enhancedComponent);
      Path root = outputDirectory.toPath().toAbsolutePath().normalize();
      Path file =
          root.resolve(javaFile.packageName.replace('.', '/'))
              .resolve(javaFile.typeSpec.name + ".java")
              .normalize();
      if (!file.startsWith(root)) throw new IOException("Unexpected output path: " + file);
      for (Path path = file; path != null && path.startsWith(root); path = path.getParent()) {
        if (Files.isSymbolicLink(path)) throw new IOException("Refusing symbolic link: " + path);
      }
      if (Files.exists(file) && !generatedSource(file)) {
        throw new IOException("Refusing to overwrite an unrelated file: " + file);
      }
      javaFile.writeTo(root);
      written.put(root.relativize(file).toString().replace('\\', '/'), hash(file));

      String targetClassName = config.output().targetClassName(component.className());
      getLog()
          .info(
              "Generated: "
                  + targetClassName
                  + " ("
                  + enhancedComponent.methods().size()
                  + " methods)");
      return true;
    } catch (IOException e) {
      throw new MojoExecutionException(
          "Failed to write generated file for " + component.className(), e);
    }
  }

  private ComponentInfo applyReadOnlyDetection(
      ComponentInfo component, ReadOnlyDetector detector, ScaffoldConfig config) {
    List<MethodInfo> enhancedMethods =
        component.methods().stream()
            .map(method -> detector.withReadOnlyDetection(method, component))
            .filter(
                method ->
                    method.readOnly()
                        || config
                            .filter()
                            .allowMethods()
                            .contains(
                                component.packageName()
                                    + "."
                                    + component.className()
                                    + "#"
                                    + method.name()))
            .toList();

    return new ComponentInfo(
        component.packageName(),
        component.className(),
        component.type(),
        component.javadoc(),
        enhancedMethods,
        component.managedEntity());
  }
}
