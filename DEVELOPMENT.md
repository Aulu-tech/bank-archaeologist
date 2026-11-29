# Development

Use Java 11. The Gradle wrapper is included.

On Windows, launch the development client with:

```cmd
Start-Bank-Archaeologist.cmd
```

For a Jagex account, use the Jagex Accounts sidebar in the development client. The launcher uses an installed `JAVA_HOME` or the shared development tools in the workspace.

Run the checks and build a JAR:

```cmd
Start-Bank-Archaeologist.cmd -Check -Offline
```

Omit `-Offline` if dependencies have not been downloaded. With Java configured, `gradlew test jar` also works.

The sidebar can be rendered with sample data using `gradlew preview`. The images are written to `build/previews` and are not included in the plugin.

Run `python tools/check_privacy.py` before sharing source or build artifacts. Local output belongs in `build/`.
