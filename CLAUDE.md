# CLAUDE.md

Standing rules for AI-assisted work in this repository.

## Project overview

Flowrunner is a business-agnostic, declarative flow/process execution engine (Java 25, Spring Boot, REST Assured). The current core is the dimension model and its validation:

- `FlowDimension` (`properties`) — schema node describing an axis flows run against (`key`, `name`, `defaultValue`, `required`, `children`); forms a tree such as environment → application → channel.
- `FlowDimensionInstance` (`properties`) — a configured value of a dimension (`dimension` = the dimension's key, `key` = the instance's own key, `name`, `metadata` map, `children`); mutable Lombok bean so visitors can adjust the tree.
- `FlowProperties` (`properties`) — `@ConfigurationProperties(prefix = "flowrunner.flow")` record binding `dimensions` (schema) and `configuration` (instances) directly from YAML.
- `FlowConfigurationValidator` (`validation`) — walks schema against instances; collects all errors, then throws `FlowConfigurationValidationException`.
- `FlowConfigurationLoader` (`validation`) — `ApplicationRunner` gated by `flowrunner.flow.validate-on-startup` (default `true`); runs `PreLoadConfigurationVisitor` beans, validation, then `PostLoadConfigurationVisitor` beans.

## Workflow

- Pull `main` before starting any work.
- Commit and push every completed change to `origin/main` without waiting to be asked; pull/rebase first if the remote has diverged.
- Never build or test locally: no Maven runs on the development machine. GitHub Actions is the only build.
- After every push, follow the CI, CodeQL and Publish Javadoc runs for that commit to their results. A task isn't done until all three pass; if one fails, read its log and push a fix straight away.
- CI commits the coverage badge back to `main` after a push, so pull again once it finishes.
- Commit messages: imperative summary line, body explaining why when it isn't obvious.
- When the config format, properties, or validation behavior changes, update the README in the same commit (Concepts sections and the Properties table).

## Build

- GitHub Actions runs `./mvnw -B verify` on every push and pull request: tests, packaging, JaCoCo report and OpenRewrite.
- OpenRewrite (`rewrite-maven-plugin`) runs during the CI build, but its edits stay on the runner and are never committed. Write the MIT license header and follow the existing formatting by hand in every new source file. It has semantically mangled YAML resources before, so suspect it when a resource behaves differently in CI than in the repository.
- CI generates Javadoc for GitHub Pages via `./mvnw -B javadoc:javadoc` (see `.github/workflows/publish-javadoc.yml`); the plugin is deliberately not bound to the default lifecycle (binding it forces a nested lifecycle fork that double-runs resource/compile phases) and its `outputDirectory` must stay `target/site`, where the Pages workflow uploads from.
- The build targets Java 25. `java.version` in `pom.xml` and `java-version` in the three workflows must change together.
- The Maven version is pinned by the Maven Wrapper in `.mvn/wrapper/maven-wrapper.properties`; workflows call `./mvnw`, never `mvn`.
- Dependency and plugin versions come from the Spring Boot parent BOM wherever possible; don't add new dependencies without asking.

## Code practices

Standards followed across the codebase — new code must match them:

- Dependency injection is constructor-based only: `private final` attributes with `@RequiredArgsConstructor` on top of every Spring component class. No field or setter injection, no `@Autowired`.
- Optional or multiple collaborators (e.g. the pre/post load visitors) are injected as `ObjectProvider<T>` and consumed with `orderedStream()`, so zero-to-many beans work without `required = false` or `List` injection.
- Immutable types are records; mutable model classes use Lombok `@Getter`/`@Setter` (no hand-written accessors or builders).
- Nullness is annotated with jspecify (`@NonNull`) where the contract matters.
- String composition uses `"...".formatted(...)`; shared constants (e.g. `Strings.EMPTY`) over literals.
- Validation-style operations collect all errors into a list and fail once at the end, rather than failing fast on the first.
- Always prioritize Lombok annotations whenever possible — use `@RequiredArgsConstructor`, `@AllArgsConstructor`, `@NoArgsConstructor` (even with visibility selectors like `@NoArgsConstructor(access = AccessLevel.PRIVATE)`) rather than hand-written constructors.

## Code style

- No defensive dual-shape handling: when code would need a conditional only to tolerate multiple equivalent input formats, normalize the input (fix the YAML/config/fixture) to one canonical form and keep the code single-path.
- `@ConfigurationProperties` bind structurally to typed Java objects only — no `Map<String, Object>` intermediates, no `@ConstructorBinding` conversion constructors, no custom converters. If the config shape can't bind directly, change the YAML format to mirror the object model.
- Mutable config model classes use Lombok `@Getter`/`@Setter` with field initializers for nested collections; immutable ones are records.
- Every source file carries the MIT license header (add it by hand, see Build).
- Stream operations: use `.toList()` instead of `.collect(Collectors.toList())` — the method reference is cleaner and more readable.
- Control flow: use explicit `if-else` statements instead of inline ternary operators (`? :`); avoid nested ternaries entirely. Ternaries reduce readability and maintainability.
- Import discipline: never use fully-qualified class names (FQNs) inline in Java code (e.g. `java.lang.reflect.Field field;`). Always add a proper `import` statement at the top of the file and reference the simple class name instead (e.g. `import java.lang.reflect.Field;` then `Field field;`). Only fall back to an FQN inline when two imported types share the same simple name and the collision can't be avoided otherwise.

## API design

- REST endpoints must use query parameters (`@RequestParam`) instead of path variables (`@PathVariable`) for filtering, pagination, sorting, and optional parameters. Path variables should be reserved for identifying a primary resource only.
- Controllers should delegate logic, not contain it. Controllers handle HTTP concerns (routing, parameter binding, status codes) only; business logic, validation, and data transformation belong in services, validators, or helper classes.

## Validation conventions

- Error messages read `Missing required dimension 'environment[dev].application'` — dimension paths qualified by instance key, one error per offending branch.
- The validator collects every error before throwing; it never fails fast on the first.
- A new validation rule ships with a dedicated YAML fixture and a failure test asserting the exact message.

## Testing

- Every task ships with a set of tests covering the change — happy path, failure cases and edge cases — focusing on behavior, not implementation details.
- Test coverage: maintain at least 70% instruction coverage (check the coverage badge or the published JaCoCo report after CI finishes). Prioritize meaningful behavior-oriented tests over edge-case code coverage.
- Write tests that verify *what the code does*, not *that it exists*. Avoid tests that only verify internal method calls or code paths that cannot be reached in practice.
- Every test class is a `@SpringBootTest` booting the real application context — no plain unit tests with hand-rolled Spring types, no `ApplicationContextRunner`.
- Constructor injection in tests via `@RequiredArgsConstructor` + `@TestConstructor(autowireMode = AutowireMode.ALL)`.
- YAML fixtures live in `src/test/resources`, one per test class, named `flow-test-<scenario>.yaml` with invalid variants suffixed `-invalid`; selected per class with `@SpringBootTest(properties = "spring.config.location=classpath:/<fixture>.yaml")`.
- Tests that assert validation failures disable startup validation with `flowrunner.flow.validate-on-startup=false` and call `FlowConfigurationValidator.validate()` directly.
- Each test class carries a class-level Javadoc summarizing the cases it covers.
