# Contributing

Thanks for helping with Localaze for Java and Spring Boot. Bug reports, fixes and documentation are all welcome.

## Before you start

- **A bug:** open an issue with what you expected and what happened, the SDK version, and the `localaze` logger's output or any `onDiagnostic` output. That output is usually the fastest route to the cause.
- **A change in behaviour, or a new option:** open an issue first, so we can agree on it before you write it.
- **A security problem:** do not open an issue. See [`SECURITY.md`](SECURITY.md).

## Behaviour changes start in the contract

Every Localaze SDK promises to behave identically, so a new or changed behaviour is not a change to one SDK. It starts as a pull request to [localaze-contract](https://github.com/localaze/localaze-contract): the rule, the conformance case and any fixture. Once it merges, this repository gets a pull request that moves `contract/` forward, and the implementation lands there. A fix that makes this SDK match the contract it already pins needs no contract change.

## Building and testing

You need JDK 17 or later. The example services also need Dart, which runs the contract's stub server.

```sh
git clone --recurse-submodules https://github.com/localaze/localaze-java.git
cd localaze-java
./gradlew build                 # every artifact, the Maven plugin's invoker builds, the starter on Boot 3 and 4
examples/run-against-stub.sh    # both example services, built and run against the stub server
```

When a change alters what the generator writes, the golden file changes with it: run `UPDATE_GOLDEN=1 ./gradlew :generator:test` and review the diff.

CI runs the same steps on JDK 17 and 21 on every pull request, and a pull request merges only when they pass.

## The rules

The rules every Localaze SDK follows are in [`contract/CLAUDE.md`](https://github.com/localaze/localaze-contract/blob/main/CLAUDE.md), and the ones specific to Java in [`CLAUDE.md`](CLAUDE.md). The ones that matter most for a contribution:

- **No public API throws.** A failure leaves the service on the text it already had, and calls `onDiagnostic` saying what failed and why.
- **No MF2 parsing and no CLDR data in the runtime.** Catalogs arrive parsed; plural rules arrive compiled into generated code.
- **Nothing newer than Java 17,** and no runtime dependency in `core/`. Every dependency there is one every service using the SDK carries.
- **Spring stays `compileOnly` in the starter.** The service brings its own Spring Boot, 3 or 4.
- **Generated output is deterministic,** and a change to it is a change to the golden file, reviewed like any other API change.

## Pull requests

- One change per pull request, with a description of what it changes and why.
- Tests for the change. A fix comes with the test that would have caught it.
- Update `CHANGELOG.md` under `Unreleased`.
- README code is checked by CI against compiled code (`contract/scripts/check-snippets.py`). To change an example, change the file it comes from, and copy the region into the README.

By contributing you agree that your contribution is licensed under the MIT License, like the rest of this repository.
