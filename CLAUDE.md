# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Project

`fr.jmini.gradle:gradle-conventions`: the Gradle convention plugins of the jmini libraries. Public repository.
One script for each plugin in `src/main/groovy`, the name of the file is the ID.

**Read `docs/adr/` before changing what a record covers.** Correct or complete a record when the code evolves, without changing its decision. A changed decision is a new record that supersedes the old one, except if it is not in a release yet.

## Commands

```
./gradlew build                                    # compile + all the tests (the CI runs it with 'asciidoctor')
./gradlew test --tests '*buildAndPublish*'         # one test
./gradlew spotlessApply                            # format the Java code of the tests, checked by build
./gradlew asciidoctor                              # docs/ -> build/docs/html5/index.html
./gradlew publishToMavenLocal                      # to try a change in another project
```

## Rules

- The project uses its own plugins: `build-logic/` compiles the same files (ADR 4). Never add a script in `build-logic/`.
- No version of Java or of a library in a plugin, and no condition on the name of a project (ADR 3). `libs.…` does not exist in a plugin: use `versionCatalogs.named('libs')`.
- The IDs, the names of the values and the tasks in `docs/plugins.adoc` are the public API (ADR 2). Update this page with the plugin.
- A plugin for only one project does not belong here.

## Tests

`ConventionsTest` builds a copy of `examples/library` with the plugins published in `build/test-repository`. This example is also the text of `docs/user-guide.adoc`, which includes all its files: keep it small.

## Documentation

- A reader can start with any page of `docs/`, except the decision records. Its first lines say what the page is for, and what the plugins are, in one or two sentences, with an example or a diagram if it helps. The details are links, not copies.
- Name the things, do not number the steps.
- One word for one thing: _plugin_ (not "conventions"), _module_ (one Gradle project of the build), _root project_, _value_ (what a project gives to a plugin), _version catalog_, _decision record_.
- A decision record starts with its status and its date. The words that it needs are defined at the start of its section "Context". It does not present the project: `docs/adr/index.adoc` does.
- `user-guide` has nothing optional: an option goes to `plugins`.
- After a change of the setup, follow `user-guide` in an empty folder.
