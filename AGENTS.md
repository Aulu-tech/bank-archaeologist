# Development

Follow the [RuneLite plugin contributor guidelines](https://github.com/runelite/example-plugin/blob/master/AGENTS.md).

- Use `Filepath` obtained from `getPluginDirectory()` for plugin file access. Keep directory resolution, migration, reads, and writes on the storage worker.
- Preserve the `internalName` and `legacyDataDirectory` settings, account separation, existing history format, and backups.
- Keep private paths, account data, and generated build files out of commits.
- Run the tests and privacy scan before updating the Plugin Hub source pin.
- Automated checks do not verify in-game behavior. Ask the user to check changed behavior in RuneLite; never automate game input.
- Keep the README focused on players. Credit Siss, and label screenshot test data clearly.
