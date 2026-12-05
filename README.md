# Container Inspector for Symfony

Visualize and explore your Symfony Dependency Injection Container with an interactive graph interface.

## Key Features

- **Interactive Graph Visualization** - See your entire service architecture at a glance with an automatic hierarchical layout
- **Smart Search & Navigation** - Find services by ID or class name with instant highlighting and one-click navigation to PHP source code
- **Dependency Analysis** - Explore service dependencies and usages interactively by expanding nodes to reveal connections
- **Multiple Configuration Profiles** - Manage different container configurations
- **Editor Synchronization** - Optional link-with-editor mode to automatically select services as you navigate your codebase
- **Performance Optimized** - Handles large containers smoothly with intelligent filtering and minification options

## How It Works

Container Inspector parses your compiled Symfony container XML file (typically found in `var/cache/dev/`) and renders it as an interactive graph. Simply configure the path to your container XML, and start exploring your service architecture visually.

Perfect for understanding complex service relationships, debugging DI issues, and onboarding new team members to your Symfony application architecture.

## Development

[`sample-apps/`](sample-apps/README.md) holds Symfony apps for testing the plugin by hand, from a tiny baseline to a 29,000-service container and a set of edge cases. Run `sample-apps/setup.sh` to build them, then open one in the sandbox IDE started by the **Run IDE** run configuration. They are not included in the built plugin.

To try a build in your own PhpStorm, close PhpStorm and run the **Install into local PhpStorm** run configuration (Gradle task `installPluginLocally`), then start PhpStorm again. It builds the plugin and replaces the `container-inspector` folder in the plugins directory of your newest PhpStorm configuration, for example `~/Library/Application Support/JetBrains/PhpStorm2026.3/plugins` on macOS. To use another IDE or version, pass `-PlocalIdePluginsDir=<plugins directory>` or set it in `~/.gradle/gradle.properties`. To go back to the Marketplace version, uninstall the plugin in Settings | Plugins, restart, and install it from the Marketplace again.

## Symfony

This plugin is not affiliated with, approved, sponsored or endorsed by the Symfony project. Symfony is a trademark of Symfony SAS.