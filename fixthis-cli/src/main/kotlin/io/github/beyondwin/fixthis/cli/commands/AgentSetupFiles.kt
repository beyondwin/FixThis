package io.github.beyondwin.fixthis.cli.commands

import io.github.beyondwin.fixthis.cli.fixThisJson
import io.github.beyondwin.fixthis.cli.readiness.FirstRunReadiness
import io.github.beyondwin.fixthis.cli.readiness.FirstRunReadinessCatalog
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import java.io.File

private const val RecoveryNoAndroidContext =
    "Run from the Android repo root, or pass --allow-global to write the global codex config anyway."
private const val RecoveryNoAppModule =
    "Run ./gradlew projects to list modules; pass the correct --package."
private const val RecoveryReleaseOnlyVariant =
    "Add a debug variant; FixThis attaches debug builds only."
private const val RecoveryViewSystemMixed =
    "Module contains View-based activities; migrate to ComponentActivity + setContent."
private const val RecoveryMissingApplicationId =
    "No unique applicationId; run from app module or pass --package."
private const val ReadinessNeedsInstall =
    "Run `fixthis install-agent --project-dir . --target all`."
private const val ReadinessConfigRecoverable =
    "Run `fixthis install-agent --project-dir . --target all --dry-run`, " +
        "inspect the diff, then rerun without --dry-run."
private const val ReadinessEnvBlocker =
    "Install missing local prerequisites, then run `fixthis doctor --project-dir . --json`."
private const val ReadinessUnsupportedBuild =
    "Install a debuggable build with the FixThis sidekick enabled."
private const val ReadinessNeedsAppLaunch =
    "Launch the debug app or click Start in the feedback console."

internal object AgentSetupFiles {
    fun write(
        projectRoot: File,
        packageName: String,
        serverName: String,
        dryRun: Boolean,
        echo: (String) -> Unit,
    ) {
        val fixThisDirectory = projectRoot.resolve(".fixthis")
        val plans = listOf(
            WritePlan(
                fixThisDirectory.resolve("project.json"),
                fixThisJson.encodeToString(projectMetadata(packageName, projectRoot)) + "\n",
            ),
            WritePlan(fixThisDirectory.resolve("agent-setup.md"), agentSetupGuide(packageName)),
            WritePlan(
                fixThisDirectory.resolve("mcp.json.template"),
                fixThisJson.encodeToString(projectScopedMcpTemplate(serverName)) + "\n",
            ),
            WritePlan(
                fixThisDirectory.resolve("agent-setup.json"),
                fixThisJson.encodeToString(agentSetupManifest(packageName, projectRoot)) + "\n",
            ),
        )

        if (dryRun) {
            plans.forEach { plan ->
                echo("Would write ${plan.file.absolutePath}")
                echo(plan.content.trimEnd())
            }
            return
        }

        fixThisDirectory.mkdirs()
        plans.forEach { plan ->
            plan.file.writeText(plan.content)
            echo("Wrote ${plan.file.absolutePath}")
        }
    }

    private fun agentSetupGuide(packageName: String): String = """
        # FixThis Agent Setup

        This Android project is configured for FixThis package `$packageName`.

        Agent sequence from the project root:

        1. Run `fixthis doctor --project-dir . --json`.
        2. Use the doctor JSON readiness result as the source of truth.
        3. Restart Claude Code, Codex, or Cursor if MCP config was written.
        4. Use MCP tool `fixthis_open_feedback_console`.

        If doctor reports `NEEDS_INSTALL`, follow its `fix`. If only the generated
        metadata is missing and the FixThis Gradle plugin is applied, run
        `./gradlew fixthisSetup` instead. Then rerun
        `fixthis doctor --project-dir . --json`.

        Never add FixThis to release builds. Do not commit `.fixthis/`.
    """.trimIndent() + "\n"

    private fun projectMetadata(packageName: String, projectRoot: File) = buildJsonObject {
        put("schemaVersion", "1.0")
        put("applicationId", packageName)
        put("projectRoot", projectRoot.absolutePath)
        put("createdBy", "fixthis agent setup")
    }

    private fun projectScopedMcpTemplate(serverName: String) = buildJsonObject {
        put(
            "mcpServers",
            buildJsonObject {
                put(
                    serverName,
                    buildJsonObject {
                        put("command", "fixthis")
                        put(
                            "args",
                            buildJsonArray {
                                add(JsonPrimitive("mcp"))
                                add(JsonPrimitive("--project-dir"))
                                add(JsonPrimitive("."))
                            },
                        )
                    },
                )
            },
        )
    }

    private fun agentSetupManifest(packageName: String, projectRoot: File): JsonObject {
        val readiness = FirstRunReadinessCatalog.configRecoverable(
            cause = "FixThis agent setup files were written; verify the debug app before opening the console.",
            details = mapOf("packageName" to packageName, "projectRoot" to projectRoot.absolutePath),
        ).copy(
            verify = "fixthis doctor --project-dir ${projectRoot.absolutePath} --json",
            fix = "Run doctor, restart the agent MCP client, then open the feedback console.",
            nextAction = "fixthis doctor --project-dir ${projectRoot.absolutePath} --json",
        )
        return buildJsonObject {
            put("schemaVersion", "1.0")
            put(
                "state",
                buildJsonObject {
                    put("packageName", packageName)
                    put("projectRoot", projectRoot.absolutePath)
                    put("detectedAt", java.time.Instant.now().toString())
                },
            )
            put("readiness", fixThisJson.encodeToJsonElement(FirstRunReadiness.serializer(), readiness).jsonObject)
            put(
                "next",
                buildJsonArray {
                    add(JsonPrimitive("fixthis doctor --project-dir ${projectRoot.absolutePath} --json"))
                    add(JsonPrimitive("fixthis_open_feedback_console"))
                },
            )
            put(
                "restartGuidance",
                "Restart Claude Code, Codex, or Cursor to reload MCP config before opening the feedback console.",
            )
            put(
                "recovery",
                buildJsonObject {
                    put("no-android-context", JsonPrimitive(RecoveryNoAndroidContext))
                    put("no-app-module", JsonPrimitive(RecoveryNoAppModule))
                    put("release-only-variant", JsonPrimitive(RecoveryReleaseOnlyVariant))
                    put("view-system-mixed", JsonPrimitive(RecoveryViewSystemMixed))
                    put("missing-application-id", JsonPrimitive(RecoveryMissingApplicationId))
                    put(
                        "readinessRecovery",
                        buildJsonObject {
                            put("NEEDS_INSTALL", JsonPrimitive(ReadinessNeedsInstall))
                            put("CONFIG_RECOVERABLE", JsonPrimitive(ReadinessConfigRecoverable))
                            put("ENV_BLOCKER", JsonPrimitive(ReadinessEnvBlocker))
                            put("UNSUPPORTED_BUILD", JsonPrimitive(ReadinessUnsupportedBuild))
                            put("NEEDS_APP_LAUNCH", JsonPrimitive(ReadinessNeedsAppLaunch))
                        },
                    )
                },
            )
        }
    }

    private data class WritePlan(val file: File, val content: String)
}
