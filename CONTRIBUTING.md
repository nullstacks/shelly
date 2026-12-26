# Contributing to Shelly

Bug reports, ideas and focused fixes are welcome.

## Before you start

- Search [existing issues](https://github.com/nullstacks/shelly/issues) first.
- For anything larger than a small fix, open an issue before writing code.
- Report vulnerabilities privately. See the [security policy](SECURITY.md).
- Never post passwords, private keys, tokens, real server addresses or unredacted logs.

## Making a change

1. Fork the repository and create a branch from `main`.
2. Read [AGENTS.md](AGENTS.md) and the [component guide](docs/redesign/COMPONENTS.md). Reuse the shared Shelly components and theme colors.
3. Keep the change focused, and add or update tests where behavior changes.
4. Build and test:

   ```sh
   ./gradlew :app:assembleDebug testDebugUnitTest
   ```

5. For interface changes, check Light, Dim and Dark, a narrow screen and large text. Add screenshots to the pull request.

See [building Shelly](docs/BUILDING.md) for build requirements. The debug build installs separately from the release app.

## License

Shelly is source-available, not open source. The [license](LICENSE) lets you fork it on GitHub to contribute, but not publish or distribute your own builds. By contributing, you agree to section 4 of the license.

Please also follow the [code of conduct](CODE_OF_CONDUCT.md).
