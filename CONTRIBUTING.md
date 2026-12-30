# Contributing

Before submitting, follow [DEVELOPMENT.md](DEVELOPMENT.md) for Maven, formatting,
static analysis and workflow checks. Keep the README startup commands working,
and update human-facing docs when build, CI, configuration or deployment changes.

## Generated code

Many sources and the POM contain Lyo Designer `Start of user code` / `End of user
code` guards. Keep handwritten Java changes within these regions; prefer model
or generator changes for generated boilerplate. The Designer model lives in
`model/BugzillaLyoArchives-Model`. The compiler properties, Jetty plugin and logging dependency in the POM
must retain Java 25, Jetty EE9 12.1 and the Logback backend when regenerating.
New Maven plugins and handwritten dependencies belong in POM user-code regions.
