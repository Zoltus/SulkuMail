// Builds SulkuMail with GraalVM into a normal Windows program without Java, which starts faster and takes less memory:
// build/native/SulkuMail/SulkuMail.exe. It shows mails with WebView2 instead of JavaFX. Needs Visual Studio's C++ tools.
//
// GraalVM leaves out what it can't see being used, so what's looked up by name while running has to be named: packages of
// the app and its libraries below, and the few classes of Java itself in windows/reachability-metadata.json.
// If a new library fails in this build only, add its package.

plugins {
    alias(libs.plugins.kotlinJvm)
}

val webView2 = configurations.create("webView2")

dependencies {
    implementation(project(":app:desktopApp"))
    compileOnly(libs.graalvm.nativeimage) // Used only while GraalVM builds the app, see KSafeKeyMove.
    webView2(libs.webview2)

    testImplementation(project(":app:shared"))
    testImplementation(libs.compose.foundation)
    testImplementation(libs.kotlin.test)
    testImplementation(libs.jna.platform) // Clicks in the web view.
    // Compose's compiler for the tests only: it adds a field to KSafeKeyMove, which GraalVM doesn't accept.
    "kotlinCompilerPluginClasspathTest"(libs.compose.compilerPlugin)
}

abstract class NativeImage @Inject constructor(
    private val exec: ExecOperations,
    private val files: FileSystemOperations,
) : DefaultTask() {
    @get:Classpath abstract val classpath: ConfigurableFileCollection
    @get:InputDirectory abstract val sources: DirectoryProperty
    @get:InputFiles abstract val dll: ConfigurableFileCollection
    @get:Nested abstract val graalVm: Property<JavaLauncher>
    @get:OutputDirectory abstract val output: DirectoryProperty

    @TaskAction
    fun build() {
        val out = output.get().asFile
        val source = sources.get().asFile
        val graal = graalVm.get().metadata.installationPath.asFile
        files.delete { delete(out) }
        out.mkdirs()
        files.copy { from(dll); into(out) }

        // In a file, as Windows limits how long a command can be.
        val arguments = File(temporaryDir, "arguments.txt")
        arguments.writeText(
            listOf(
                "-cp \"${classpath.joinToString(File.pathSeparator) { it.path.replace('\\', '/') }}\"",
                "-H:+UnlockExperimentalVMOptions",
                "-H:ConfigurationFileDirectories=$source",
                "-H:Preserve=" + listOf(
                    "fi.sulku.sulkumail.*", // what's read from JSON, the database, WebView2
                    "org.jetbrains.skia.*", "org.jetbrains.skiko.*", // Compose's drawing
                    "com.sun.jna", "com.sun.jna.ptr", "com.sun.jna.win32", "com.sun.jna.platform.win32", // Windows' functions
                    "io.github.vinceglb.filekit.dialogs.platform.windows.*", // the save dialog
                    "androidx.datastore.preferences", // KSafe's files
                ).joinToString(",") { "package=$it" },
                "-H:IncludeResources=composeResources/.*|skiko-windows-x64.*|icudtl.dat|com/sun/jna/win32-x86-64/.*",
                "-H:+AddAllCharsets", // Old mails use many.
                "-H:+IncludeAllLocales", // Dates in the user's language.
                "--enable-native-access=ALL-UNNAMED",
                "-Djava.awt.headless=false",
                "-R:MaxHeapSize=512m",
                "-R:MaxNewSize=8m", // Otherwise it cleans up its memory only after tens of megabytes more.
                "-H:NativeLinkerOption=/SUBSYSTEM:WINDOWS", // No console window.
                "-H:NativeLinkerOption=/ENTRY:mainCRTStartup",
                "-H:NativeLinkerOption=/MANIFEST:EMBED",
                "-H:NativeLinkerOption=/MANIFESTINPUT:$source/SulkuMail.manifest",
                "-o $out/SulkuMail",
                "fi.sulku.sulkumail.graalvm.MainKt",
            ).joinToString("\n") { it.replace('\\', '/') }
        )
        exec.exec {
            workingDir = temporaryDir
            environment("JAVA_HOME", graal)
            commandLine(File(graal, "bin/native-image.cmd"), "@$arguments")
        }
        // Compose and Java look for these in Java's folder, which is this one: see Main.kt.
        files.copy { from(File(out, "jawt.dll")); into(File(out, "bin")) }
        files.copy { from(File(graal, "lib/fontconfig.bfc")); into(File(out, "lib")) }
    }
}

val graalVmLauncher = javaToolchains.launcherFor {
    languageVersion = JavaLanguageVersion.of(25)
    vendor = JvmVendorSpec.GRAAL_VM
    nativeImageCapable = true
}

val isWindows = System.getProperty("os.name").startsWith("Windows")
val dllPath: String = layout.buildDirectory.file("webview2/webview2.dll").get().asFile.path

val webView2Dll = tasks.register<Exec>("webView2Dll") {
    enabled = isWindows
    inputs.files("windows", webView2)
    outputs.file(dllPath)
    workingDir = temporaryDir
    commandLine("cmd", "/c", file("windows/webview2.bat"))
    val needed = listOf(webView2.elements.map { it.single() }, graalVmLauncher.map { it.metadata.installationPath })
    val dll = dllPath
    argumentProviders.add { needed.map { it.get().asFile.path } + dll }
}

tasks.test { // Shows hostile mails in the real WebView2, in a small window.
    enabled = isWindows
    inputs.files(webView2Dll)
    systemProperty("sulkumail.webview2", dllPath)
    systemProperty("user.home", temporaryDir.path) // WebView2's files go there.
}

tasks.register<NativeImage>("nativeImage") {
    group = "compose desktop"
    classpath.from(tasks.jar, configurations.runtimeClasspath.map { jars -> jars.filter { !it.name.startsWith("javafx-") } })
    sources = layout.projectDirectory.dir("windows")
    dll.from(webView2Dll)
    graalVm = graalVmLauncher
    output = layout.buildDirectory.dir("native/SulkuMail")
}
