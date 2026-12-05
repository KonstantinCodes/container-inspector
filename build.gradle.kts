plugins {
    id("org.jetbrains.kotlin.jvm") version "2.5.0"
    id("org.jetbrains.intellij.platform") version "2.20.1"
    idea
}

group = "codes.konstantin"
version = "2.0.0"

// The sample Symfony apps hold a lot of PHP (vendor/, generated classes): keep IDEA from indexing them.
idea {
    module {
        excludeDirs.add(file("sample-apps"))
    }
}

repositories {
    mavenCentral()

    intellijPlatform {
        defaultRepositories()
    }
}

dependencies {
    // Eclipse Layout Kernel for graph layout (both artifacts must have the same version)
    val elkVersion = "0.12.2"
    implementation("org.eclipse.elk:org.eclipse.elk.core:$elkVersion")
    implementation("org.eclipse.elk:org.eclipse.elk.alg.layered:$elkVersion")

    // YAML parsing for config files
    implementation("org.yaml:snakeyaml:2.7")

    // JSON parsing
    implementation("org.json:json:20260814")

    // Test dependencies
    testImplementation("org.jetbrains.kotlin:kotlin-test")
    testImplementation("org.jetbrains.kotlin:kotlin-test-junit")

    intellijPlatform {
        phpstorm("2026.3.1")
        bundledPlugin("com.jetbrains.php")
        // Coverage API is a separate platform module since 2025.x layouts
        bundledModule("intellij.platform.coverage")
        bundledModule("intellij.platform.coverage.agent")

        pluginVerifier()
        zipSigner()
    }
}

kotlin {
    // Java 21 bytecode runs on every supported IDE (2026.1 ships JBR 21, 2026.3 ships JBR 25)
    jvmToolchain(21)

    compilerOptions {
        // Call platform interface default methods directly instead of generating stubs that
        // override them (which the Plugin Verifier reports as deprecated/experimental API overrides)
        jvmDefault.set(org.jetbrains.kotlin.gradle.dsl.JvmDefaultMode.NO_COMPATIBILITY)
    }
}

intellijPlatform {
    // No GUI Designer forms or Java @NotNull to instrument; also avoids the Ant-based task deprecated in Gradle 10
    instrumentCode = false

    pluginVerification {
        ides {
            // Latest PhpStorm of every supported major release (sinceBuild 261 and newer)
            create(org.jetbrains.intellij.platform.gradle.IntelliJPlatformType.PhpStorm, "2026.1.5.2")
            create(org.jetbrains.intellij.platform.gradle.IntelliJPlatformType.PhpStorm, "2026.2.6")
            recommended()
        }
    }
}

tasks {
    buildPlugin {
        from("LICENSE")
        from("THIRD_PARTY_LICENSES.md")
        from("licenses_of_third_party_libraries") {
            into("licenses_of_third_party_libraries")
        }
        from("notices_for_third_party_libraries") {
            into("notices_for_third_party_libraries")
        }
    }

    patchPluginXml {
        sinceBuild.set("261")
        // No upper bound: stay installable on future IDE releases
        untilBuild.set(provider { null })

        changeNotes.set("""
            <h3>2.0.0</h3>
            <ul>
                <li><strong>Platform Update</strong> - Compatible with PhpStorm 2026.1 and newer, built against PhpStorm 2026.3</li>
                <li><strong>Parser Fixes</strong> - Inline (anonymous) services no longer show up as a service without id, and a malformed tag attribute no longer prevents the container from loading</li>
                <li><strong>Faster Layout</strong> - Large graphs are laid out much faster, in a cancellable background task, and the view starts on the graph</li>
                <li><strong>Layout Limits</strong> - Views larger than the layout limits (6,000 services or 15,000 dependencies by default, adjustable in Settings | Tools | Container Inspector for Symfony), or whose layout may not fit in the IDE's memory, are shown as a grid with a banner offering to raise the limits and lay them out anyway. A layout that runs low on memory is stopped instead of breaking the IDE</li>
            </ul>
            <h3>1.2.1</h3>
            <ul>
                <li><strong>Enhanced Trace Options</strong> - Converted full trace icon to menu with three options:</li>
                <ul>
                    <li>Full Trace - Shows complete dependency chains</li>
                    <li>Trace on Hover - Shows trace for services you hover over</li>
                    <li>Trace on Active - Shows trace for the service currently active in editor</li>
                </ul>
            </ul>
            <h3>1.2.0</h3>
            <ul>
                <li><strong>Code Coverage Support</strong> - Service nodes now display test coverage percentages when coverage data is available.</li>
            </ul>
            <h3>1.1.0</h3>
            <ul>
                <li>Added "Pin Selected Service" toggle to prevent selection changes when navigating</li>
                <li>Added visual indicator for service currently active in editor</li>
            </ul>
            <h3>1.0.0</h3>
            <ul>
                <li>Initial release</li>
                <li>Container XML parsing and visualization</li>
                <li>Service search and filtering</li>
                <li>Dependency graph exploration</li>
                <li>Navigation to PHP classes</li>
            </ul>
        """.trimIndent())
    }

    signPlugin {
        certificateChain.set(System.getenv("CERTIFICATE_CHAIN"))
        privateKey.set(System.getenv("PRIVATE_KEY"))
        password.set(System.getenv("PRIVATE_KEY_PASSWORD"))
    }

    publishPlugin {
        token.set(System.getenv("PUBLISH_TOKEN"))
    }
}

// Install the built plugin into a locally installed IDE, to try it with your real settings and projects.
// The target is the IDE's user plugins directory: set it with -PlocalIdePluginsDir=... (or in
// ~/.gradle/gradle.properties, or the LOCAL_IDE_PLUGINS_DIR environment variable); otherwise the newest
// PhpStorm configuration directory is used. Only this plugin's own folder in there is replaced.
interface InstallPluginServices {
    @get:Inject val files: FileSystemOperations
    @get:Inject val archives: ArchiveOperations
}

tasks.register("installPluginLocally") {
    group = "intellij platform"
    description = "Installs the built plugin into the local PhpStorm (close PhpStorm first, then start it again)"
    dependsOn(tasks.buildPlugin)

    val services = objects.newInstance<InstallPluginServices>()
    val pluginZip = tasks.buildPlugin.flatMap { it.archiveFile }
    val pluginDirName = project.name
    val pluginVersion = project.version.toString()
    val configuredPluginsDir = providers.gradleProperty("localIdePluginsDir")
        .orElse(providers.environmentVariable("LOCAL_IDE_PLUGINS_DIR"))
    val installWhileRunning = providers.gradleProperty("installWhileRunning").map { it.toBoolean() }.orElse(false)
    val userHome = providers.systemProperty("user.home")
    val osName = providers.systemProperty("os.name")
    val appData = providers.environmentVariable("APPDATA")

    doLast {
        val pluginsDir = configuredPluginsDir.orNull?.let { File(it) } ?: run {
            val os = osName.get().lowercase()
            val jetBrainsDir = when {
                "mac" in os -> File(userHome.get(), "Library/Application Support/JetBrains")
                "win" in os -> File(appData.orNull ?: throw GradleException("APPDATA is not set: pass -PlocalIdePluginsDir=<the IDE's plugins directory>"), "JetBrains")
                else -> File(userHome.get(), ".local/share/JetBrains")
            }
            val versionPattern = Regex("""PhpStorm(\d{4})\.(\d+)""")
            val newest = jetBrainsDir.listFiles().orEmpty()
                .mapNotNull { dir -> versionPattern.matchEntire(dir.name)?.let { dir to (it.groupValues[1].toInt() * 100 + it.groupValues[2].toInt()) } }
                .maxByOrNull { it.second }?.first
                ?: throw GradleException(
                    "No PhpStorm configuration directory found in $jetBrainsDir. " +
                        "Pass -PlocalIdePluginsDir=<the IDE's plugins directory>, e.g. .../JetBrains/PhpStorm2026.3/plugins"
                )
            File(newest, "plugins")
        }.canonicalFile

        // Safety: only ever replace this plugin's own folder inside a plugins directory
        if (pluginsDir.name != "plugins") {
            throw GradleException("$pluginsDir is not an IDE plugins directory (its name must be \"plugins\")")
        }
        val target = File(pluginsDir, pluginDirName).canonicalFile
        if (target.parentFile != pluginsDir || target.name != pluginDirName) {
            throw GradleException("Refusing to replace $target: it is not $pluginDirName directly inside $pluginsDir")
        }

        // Do not swap the files of a plugin that a running IDE has loaded
        val runningIde = ProcessHandle.allProcesses()
            .map { it.info().command().orElse("") }
            .filter { command ->
                val path = command.replace('\\', '/').lowercase()
                "/.gradle/" !in path && (
                    path.endsWith("phpstorm.app/contents/macos/phpstorm") ||
                        path.endsWith("/bin/phpstorm") || path.endsWith("/bin/phpstorm.sh") ||
                        path.endsWith("/bin/phpstorm64.exe") || path.endsWith("/bin/phpstorm.exe")
                    )
            }
            .findFirst().orElse(null)
        if (runningIde != null && !installWhileRunning.get()) {
            throw GradleException(
                "PhpStorm is running ($runningIde). Close it and run this task again, " +
                    "or pass -PinstallWhileRunning=true to install anyway and restart PhpStorm afterwards."
            )
        }

        pluginsDir.mkdirs()
        services.files.delete { delete(target) }
        services.files.copy {
            from(services.archives.zipTree(pluginZip.get().asFile))
            into(pluginsDir)
        }
        if (!File(target, "lib").isDirectory) {
            throw GradleException("Installing failed: $target/lib is missing after unpacking ${pluginZip.get().asFile}")
        }
        logger.lifecycle("Installed $pluginDirName $pluginVersion into $target")
        logger.lifecycle(if (runningIde != null) "Restart PhpStorm to load it." else "Start PhpStorm to use it.")
    }
}
