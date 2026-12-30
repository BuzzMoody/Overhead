# Contributing to Overhead

This repository is private, so only people who have been given access can see it.

## Report a problem or suggest a feature

- [**Report a problem**](https://github.com/BuzzMoody/Overhead/issues/new?template=problem.yml) if something isn't
  working.
- [**Suggest a feature**](https://github.com/BuzzMoody/Overhead/issues/new?template=suggestion.yml) if there's
  something Overhead should do, or do differently.
- For a security problem, read [the security page](SECURITY.md) first.

Leave out API keys and your exact location, and check your screenshots and logs for them too.

## Change the code

For anything bigger than a small fix, please suggest it first.

### What fits Overhead

- **Worth looking up for.** An alert should mean there's an aircraft you can see. Fewer, better alerts win.
- **Easy on the battery.** It runs all day, so every location fix and request counts.
- **Private.** Your location only goes to the services needed to find aircraft, and is never logged.
- **Polite to other services.** Stay within their limits, credit them, and never work around a block.

### Make your change

1. Make a branch from the latest `main`.
2. Read [Developing Overhead](DEVELOPMENT.md): how it works, what each file does and how to build it.
3. Add tests for anything that could go wrong without being noticed.
4. Run `./gradlew lintDebug testDebugUnitTest`.
5. If you changed something people will notice, update the README.
6. If you changed how anything looks, [draw the README's screenshots again](DEVELOPMENT.md#screenshots) in the same pull
   request. The checks fail if they're out of date.

### Open a pull request

Keep it to one change, and fill in both parts of the template:

- **Release notes:** what changes for people using the app, in plain English. This is copied into the release as is.
- **Details:** how it works, what you tested, and what you didn't.

Add a screenshot if something looks different. GitHub runs the checks on every pull request.
Leave the version number alone: a release raises it.

Overhead is under the [MIT licence](LICENSE), and what you contribute is shared under it too.
