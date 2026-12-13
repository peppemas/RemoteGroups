# RemoteGroups

RemoteGroups automatically groups recent remote projects by machine in the **Projects and Files** panel of IntelliJ IDEA Home.

## How it works

Each machine appears as an expandable group, even when it has only one project. The group appears where its most recent project would appear, and its projects keep their original order. Groups start expanded and remember their expanded or collapsed state for the current IDE session.

RemoteGroups uses the environment name supplied by IntelliJ's remote project provider. If that name is unavailable, it can identify the host from SSH, SFTP, and Remote Development URIs. It also recognizes WSL distributions from paths that use `wsl$` or `wsl.localhost`. Projects that cannot be matched to a machine stay in the main list.

Open projects and use their context menus as usual. The groups update when IntelliJ refreshes its recent projects list and require no additional connections to remote machines.

## Install

RemoteGroups requires IntelliJ IDEA 2026.3 (build 263) or later. It was tested on IntelliJ IDEA 2026.3.1.

### Install and update from GitHub

1. In IntelliJ IDEA, open **Settings → Plugins**, click the gear icon, and select **Manage Plugin Repositories**.
2. Click **+**, add the URL below, and save the settings.

   ```text
   https://raw.githubusercontent.com/peppemas/RemoteGroups/refs/heads/main/updatePlugins.xml
   ```

3. In the **Marketplace** tab, search for **RemoteGroups** and click **Install**. Restart the IDE if prompted.

IntelliJ checks this repository for new versions. When publishing a release, update [`updatePlugins.xml`](updatePlugins.xml) with the plugin version and the URL of the ZIP attached to that release.

### Install from disk

1. Download the `RemoteGroups-*.zip` plugin asset from [GitHub Releases](https://github.com/peppemas/RemoteGroups/releases/latest) or build it from source.
2. In IntelliJ IDEA, open **Settings → Plugins**, click the gear icon, and select **Install Plugin from Disk**.
3. Select the ZIP, restart IntelliJ IDEA, and open **Projects and Files** in IntelliJ IDEA Home.

## Build and test

Use JDK 25 and the Gradle wrapper. On Windows, run:

```powershell
.\gradlew.bat test buildPlugin
```

On macOS or Linux, run:

```sh
./gradlew test buildPlugin
```

The distribution ZIP is written to `build/distributions/`. To build against an existing IntelliJ IDEA 2026.3 installation, pass `-PlocalIdePath` with its path:

```powershell
.\gradlew.bat test buildPlugin '-PlocalIdePath=C:\path\to\IntelliJ IDEA'
```

If Gradle dependencies are unavailable, Windows users can compile and package the plugin directly against the installed IDE:

```powershell
.\tools\build-local.ps1 -IdeHome '<IntelliJ IDEA 2026.3 directory>' -JdkHome '<JDK 25 directory>'
```

To run the tests before packaging with this script, also pass `-JunitJar '<junit-4.13.2.jar>'` and `-HamcrestJar '<hamcrest-core-1.3.jar>'`.

## Compatibility

RemoteGroups integrates with internal IntelliJ IDEA Home classes to group entries from remote providers while preserving their native actions. The plugin manifest allows builds starting at 263 with no upper limit. Later versions may change those classes and need separate verification.
