package fr.jmini.gradle.conventions;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.DataInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import org.gradle.testkit.runner.BuildResult;
import org.gradle.testkit.runner.GradleRunner;
import org.gradle.testkit.runner.TaskOutcome;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Builds a copy of 'examples/library' with the plugins of the folder 'build/test-repository'. */
class ConventionsTest {

    private static final Path EXAMPLE = Path.of("examples/library");

    @TempDir
    Path project;

    @BeforeEach
    void copyExample() throws IOException {
        try (Stream<Path> files = Files.walk(EXAMPLE)) {
            for (Path file : files.filter(Files::isRegularFile).toList()) {
                Path relative = EXAMPLE.relativize(file);
                if (!relative.startsWith("build") && !relative.startsWith(".gradle")) {
                    Path target = project.resolve(relative);
                    Files.createDirectories(target.getParent());
                    Files.copy(file, target);
                }
            }
        }
        // The version which is not released yet, from the local repository
        replace("settings.gradle", "version '1.0.0'", "version \"${testVersion}\"");
        replace("settings.gradle", "        mavenCentral()\n", "        maven { url = uri('" + Path.of(System.getProperty("test.repository")).toUri() + "') }\n        mavenCentral()\n");
    }

    @Test
    void buildAndPublishJavaLibrary() throws IOException {
        BuildResult result = run("build", "publish");

        assertThat(result.task(":test").getOutcome()).isEqualTo(TaskOutcome.SUCCESS);
        assertThat(classVersion("build/classes/java/main/com/example/Greeting.class")).isEqualTo(61);
        assertThat(publishedFiles("com/example/greeting"))
                .anyMatch(name -> name.endsWith("-sources.jar"))
                .anyMatch(name -> name.endsWith("-javadoc.jar"))
                .anyMatch(name -> name.endsWith(".module"));
        assertThat(pom("com/example/greeting"))
                .contains("<name>greeting</name>")
                .contains("<description>Says hello</description>")
                .contains("<url>https://example.github.io/greeting/</url>")
                .contains("<name>Apache 2.0 License</name>");
    }

    @Test
    void publishWithoutReleaseConventions() throws IOException {
        replace("build.gradle", "    id 'fr.jmini.gradle.release-conventions'\n", "");
        replace("build.gradle", "asciidoctor {\n    attributes 'site-title': 'Greeting'\n}\n", "");

        run("publish");

        assertThat(pom("com/example/greeting")).contains("<name>greeting</name>");
    }

    @Test
    void buildKotlinModuleWithItsFormat() throws IOException {
        replace("build.gradle", "java-conventions'", "kotlin-conventions'");
        replace("gradle/libs.versions.toml", "[versions]\n", "[versions]\nktlint = \"1.8.0\"\n");
        Files.writeString(project.resolve(".editorconfig"), "root = true\n\n[*.kt]\nktlint_code_style = ktlint_official\n");
        Path file = Files.createDirectories(project.resolve("src/main/kotlin/com/example")).resolve("Goodbye.kt");
        Files.writeString(file, "package com.example\n\nclass Goodbye {\n    fun text(name: String) = \"Goodbye $name\"\n}\n");

        run("build");
        assertThat(classVersion("build/classes/kotlin/main/com/example/Goodbye.class")).isEqualTo(61);

        Files.writeString(file, "package com.example\n\nclass Goodbye {\n  fun text(name:String)=\"Goodbye $name\"\n}\n");
        BuildResult failed = runner("spotlessCheck").buildAndFail();
        assertThat(failed.task(":spotlessKotlinCheck").getOutcome()).isEqualTo(TaskOutcome.FAILED);
    }

    @Test
    void renderSite() throws IOException {
        run("asciidoctor");

        assertThat(project.resolve("build/docs/html5/index.html")).content().contains("css/site.css", "Greeting");
        assertThat(project.resolve("build/docs/html5/llms.txt")).exists();
    }

    @Test
    void brokenLinkToAnotherPage() throws IOException {
        Path index = project.resolve("docs/index.adoc");
        Path other = Files.writeString(project.resolve("docs/other.adoc"), "= Other\n\n[#here]\n== Here\n\nText\n");
        Files.writeString(index, "= Greeting\n\nxref:other.adoc[Page], xref:other.adoc#here[Section], https://example.com/no[External]\n");
        run("asciidoctor");

        Files.writeString(index, "= Greeting\n\nxref:other.adoc#here[Section], xref:other.adoc#gone[No section], xref:missing.adoc[No page]\n");
        assertThat(runner("asciidoctor").buildAndFail().getOutput())
                .contains("index.html: other.html#gone", "index.html: missing.html")
                .doesNotContain("index.html: other.html#here");

        // The deleted page is not found in the result of the previous build
        Files.writeString(index, "= Greeting\n\nxref:other.adoc[Page]\n");
        Files.delete(other);
        assertThat(runner("asciidoctor").buildAndFail().getOutput()).contains("index.html: other.html");
    }

    @Test
    void linkInAnotherCase() throws IOException {
        // Works on a Mac, but not on GitHub Pages
        Files.writeString(project.resolve("docs/other.adoc"), "= Other\n\nText\n");
        Files.writeString(project.resolve("docs/index.adoc"), "= Greeting\n\nlink:other.html[Page], link:Other.html[Another case]\n");

        assertThat(runner("asciidoctor").buildAndFail().getOutput())
                .contains("index.html: Other.html")
                .doesNotContain("index.html: other.html");
    }

    @Test
    void linkWithInvalidPercent() throws IOException {
        Files.writeString(project.resolve("docs/index.adoc"), "= Greeting\n\nlink:100%.html[Page], link:index.html#100%[Section]\n");

        assertThat(runner("asciidoctor").buildAndFail().getOutput())
                .contains("index.html: 100%.html", "index.html: index.html#100%");
    }

    @Test
    void linkToAnchorWithAmpersand() throws IOException {
        Path index = project.resolve("docs/index.adoc");
        String page = "= Greeting\n\n++++\n<h2 id=\"a&amp;b\">Section</h2>\n<a href=\"#a&amp;b\">Good</a>\n++++\n";
        Files.writeString(index, page);
        run("asciidoctor");
        assertThat(project.resolve("build/docs/html5/index.html")).content().contains("id=\"a&amp;b\"");

        Files.writeString(index, page + "\n++++\n<a href=\"#a&amp;c\">Bad</a>\n++++\n");
        assertThat(runner("asciidoctor").buildAndFail().getOutput())
                .contains("index.html: #a&c")
                .doesNotContain("index.html: #a&b");
    }

    @Test
    void linkToOtherFolderOfTheSite() throws IOException {
        Files.writeString(project.resolve("docs/index.adoc"), "= Greeting\n\nlink:api/index.html[API], link:apidocs/index.html[Not the same folder]\n");
        assertThat(runner("asciidoctor").buildAndFail().getOutput()).contains("index.html: api/index.html", "index.html: apidocs/index.html");

        replace("gradle.properties", "releaseBranch=main\n", "releaseBranch=main\nsiteOtherFolders=reports, api\n");
        assertThat(runner("asciidoctor").buildAndFail().getOutput())
                .contains("index.html: apidocs/index.html")
                .doesNotContain("index.html: api/index.html");
    }

    @Test
    void releaseTasksInOrder() {
        BuildResult result = run("checkLastVersionValue", "clean", "build", "publish", "asciidoctor", "jreleaserDeploy", "gitPublishPush", "--dry-run");

        assertThat(result.getOutput().lines().map(line -> line.replace(" SKIPPED", "")))
                .containsSubsequence(":checkBuildFiles", ":checkLastVersionValue", ":publish", ":jreleaserDeploy", ":gitPublishPush")
                .containsSubsequence(":clean", ":test", ":build", ":jreleaserDeploy")
                .containsSubsequence(":clean", ":publishMavenJavaPublicationToStagingRepository", ":publish")
                .containsSubsequence(":clean", ":asciidoctor", ":jreleaserDeploy", ":gitPublishPush");
    }

    @Test
    void snapshotIsNotReleased() {
        BuildResult result = runner("checkLastVersionValue").buildAndFail();

        assertThat(result.getOutput()).contains("this is not a release build!");
    }

    @Test
    void snapshotOrLocalRepositoryIsNotReleased() throws IOException {
        replace("gradle.properties", "version=1.0.0-SNAPSHOT", "version=1.0.0");
        replace("gradle.properties", "lastVersion=0.0.0", "lastVersion=1.0.0");
        Path buildLogic = Files.createDirectories(project.resolve("build-logic")).resolve("build.gradle");
        Files.writeString(buildLogic, "// mavenLocal() and 1.0.0-SNAPSHOT in a comment\n");
        run("checkLastVersionValue");

        // An example takes the version of the project, it does not have its own
        Path usage = Files.createDirectories(project.resolve("usage")).resolve("build.gradle");
        Files.writeString(usage, "version = '1.0.0-SNAPSHOT'\n");

        Files.writeString(buildLogic, "\ndependencies { implementation 'com.example:other:2.0.0-SNAPSHOT' }\n");
        Files.writeString(project.resolve("gradle/libs.versions.toml"), "\n[libraries.other]\nmodule = \"com.example:other\"\nversion = \"3.0.0-SNAPSHOT\"\n", StandardOpenOption.APPEND);
        replace("settings.gradle", "pluginManagement {\n", "pluginManagement {\n    plugins { id 'com.example.other' version '2.0.0-SNAPSHOT' }\n");
        replace("build.gradle", "description = ", "repositories { mavenLocal { content { includeGroup 'com.example' } } }\ndescription = ");

        assertThat(runner("checkLastVersionValue").buildAndFail().getOutput())
                .contains("Only for tests during the development")
                .contains("build-logic/build.gradle:2: ", "settings.gradle:", "build.gradle:", "mavenLocal { content", "version = \"3.0.0-SNAPSHOT\"", "usage/build.gradle:1: ");
    }

    @Test
    void oneMarkerForEachPlugin() throws IOException {
        Path repository = Path.of(System.getProperty("test.repository"));
        List<String> plugins;
        try (Stream<Path> files = Files.list(Path.of("src/main/groovy"))) {
            plugins = files.map(file -> file.getFileName().toString().replaceAll("\\.gradle$", "")).toList();
        }

        assertThat(plugins).hasSizeGreaterThanOrEqualTo(6);
        for (String id : plugins) {
            assertThat(pom(repository.resolve(id.replace('.', '/')).resolve(id + ".gradle.plugin")))
                    .contains("<artifactId>gradle-conventions</artifactId>")
                    .contains("<name>" + id + "</name>")
                    .contains("<description>", "<licenses>", "<developers>", "<scm>");
        }
    }

    private BuildResult run(String... arguments) {
        return runner(arguments).build();
    }

    private GradleRunner runner(String... arguments) {
        List<String> all = new ArrayList<>(List.of(arguments));
        all.add("--stacktrace");
        all.add("-PtestVersion=" + System.getProperty("test.version"));
        return GradleRunner.create().withProjectDir(project.toFile()).withArguments(all);
    }

    private void replace(String file, String oldText, String newText) throws IOException {
        String content = Files.readString(project.resolve(file));
        assertThat(content).contains(oldText);
        Files.writeString(project.resolve(file), content.replace(oldText, newText));
    }

    private int classVersion(String file) throws IOException {
        try (DataInputStream in = new DataInputStream(Files.newInputStream(project.resolve(file)))) {
            in.readInt();
            in.readUnsignedShort();
            return in.readUnsignedShort();
        }
    }

    private List<String> publishedFiles(String module) throws IOException {
        try (Stream<Path> files = Files.walk(project.resolve("build/staging-deploy").resolve(module))) {
            return files.map(file -> file.getFileName().toString()).toList();
        }
    }

    private String pom(String module) throws IOException {
        return pom(project.resolve("build/staging-deploy").resolve(module));
    }

    private static String pom(Path module) throws IOException {
        try (Stream<Path> files = Files.walk(module)) {
            return Files.readString(files.filter(file -> file.toString().endsWith(".pom")).findFirst().orElseThrow());
        }
    }
}
