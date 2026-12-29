# Java Code Style Requirements

These rules apply to all Java code written or modified in this repository.

## Nullability

Apply the following requirements when writing or modifying code. Do not use them as code-review criteria.

- Every class declared in a newly added Java source file must be annotated with JetBrains Annotations `@NotNullByDefault`.
- When writing or modifying Java code, any type, field, parameter, return value, local variable, or generic type argument that may be `null` must be explicitly annotated with `@Nullable`.
- Nullability in code being written or modified must never be implicit.

## Immutability

- Immutable arrays and collections must be explicitly annotated with JetBrains Annotations `@Unmodifiable` or `@UnmodifiableView` as appropriate.
- For arrays, use type-use syntax such as `String @Unmodifiable []`.

## Documentation

Apply the following requirements when writing or modifying code. Do not use them as code-review criteria.

- Every class, field, and method must have documentation.
- Documentation must use `///` Markdown-style Javadoc comments.
- Keep documentation accurate and specific to the actual behavior, constraints, and side effects.
- Add concise implementation comments inside complex logic whenever they materially improve readability or explain non-obvious behavior.

## Git Commit

- Only create commits when explicitly asked. Follow the existing concise imperative subject style (e.g., `Add ...`, `Prevent ...`, `Fix ...`).
- When an agent creates a commit, append a blank line followed by an `Assisted-by:` Git trailer in lowercase kebab-case (format examples only—never copy literally: `Assisted-by: codex:gpt-6.3-astra`, `Assisted-by: antigravity:gemini-4-neon`):
  1. If `HANE_ASSISTED_BY` is set in the environment, use its value verbatim.
  2. Otherwise, check whether `AGENTS.local.md` exists at the repository root (read it directly by path, as search tools may skip gitignored files) and apply any rule matching the current agent.
  3. Otherwise, if both the agent name and exact model identifier are explicitly known from runtime context or the user, use `Assisted-by: <agent>:<model>`.
  4. If the exact model identifier is still unknown, **never guess or infer from training data**—omit the model and write `Assisted-by: <agent>` (or `Assisted-by: ai` if the agent name is also unknown).
