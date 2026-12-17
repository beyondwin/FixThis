package io.github.beyondwin.fixthis.mcp.tools

// Tool descriptions are the contract agents see. Keep them in step with the handlers.
internal const val PACKAGE_NAME_DESCRIPTION =
    "Android application id. If omitted, .fixthis/project.json or server --package is used."
internal const val SESSION_ID_DESCRIPTION =
    "Feedback session id. If omitted, the active session is used; when none is active, " +
        "the latest open session is resumed or a new one is created."
internal const val STATUS_DESCRIPTION =
    "Check whether the FixThis sidekick bridge is reachable for the debug app. " +
        "Returns the current activity, Compose root count, source-index availability, and install freshness. " +
        "installStale=true means host sources are newer than the installed APK, " +
        "so source file:line hints can be wrong until the app is reinstalled. " +
        "installStale=false with an installStaleReason means freshness could not be fully checked. " +
        "An unreachable bridge is returned as a tool error."
internal const val GET_CURRENT_SCREEN_DESCRIPTION =
    "Inspect the current Compose screen through the FixThis sidekick bridge. " +
        "Returns the activity and each Compose root with its merged and unmerged semantics nodes. " +
        "This is a live read: it returns no screenshot and saves nothing to a feedback session. " +
        "fixthis_capture_screen saves a snapshot and can include a screenshot."
internal const val VERIFY_UI_CHANGE_DESCRIPTION =
    "Check whether text is present on the current screen through the FixThis sidekick bridge. " +
        "Matches expectedText as a case-insensitive substring of any node's text or content description, " +
        "anywhere on the screen. Returns found and the first matched text. " +
        "The check is not tied to a feedback item and saves no receipt; " +
        "fixthis_verify_feedback checks a claimed item's target and saves one."
internal const val OPEN_FEEDBACK_CONSOLE_DESCRIPTION =
    "Start or return the local FixThis feedback console and make its feedback session active. " +
        "Resumes the current or latest open session unless newSession is true, and creates one if none exists. " +
        "Returns consoleUrl, sessionId, whether the session was resumed, and the session data; " +
        "it does not launch a browser. consoleUrl carries an access capability, so treat it as a secret."
internal const val LIST_FEEDBACK_SESSIONS_DESCRIPTION =
    "List persisted FixThis feedback sessions for this project. " +
        "Closed sessions are omitted unless includeClosed is true. " +
        "Saved sessions that could not be loaded are reported in skippedSessions."
internal const val CAPTURE_SCREEN_DESCRIPTION =
    "Capture the current Android screen into a FixThis feedback session. " +
        "Saves a snapshot with semantics nodes and, unless the app has screenshots turned off, a screenshot. " +
        "Returns sessionId and the saved screen. It adds no feedback item. " +
        "fixthis_get_current_screen reads the screen without saving it."
internal const val NAVIGATE_APP_DESCRIPTION =
    "Perform one debug-only navigation action against the app and optionally capture the resulting screen. " +
        "Sends a single back, tap, or swipe to the current window, which can change app state. " +
        "Swipes start at the center of the window. " +
        "The resulting screen is saved to the feedback session unless captureAfter is false."
internal const val LIST_FEEDBACK_DESCRIPTION =
    "List feedback queue summaries for the active FixThis feedback session. " +
        "By default the items array contains only SENT feedback that is not resolved or wont_fix; " +
        "pass includeAll=true to include drafts and finished items."
internal const val READ_FEEDBACK_DESCRIPTION =
    "Read the feedback queue as annotation JSON and Markdown. " +
        "By default returns only SENT items that are not yet resolved. " +
        "Pass includeAll=true to receive everything; passing itemId always returns that item regardless of state."
internal const val CLAIM_FEEDBACK_DESCRIPTION =
    "Mark a feedback item as in-progress before starting work. " +
        "Call it after reading the item and before making code changes. Returns the updated item. " +
        "The user's browser console reflects the change within 2 seconds. " +
        "The item stays in_progress until fixthis_resolve_feedback records an outcome; " +
        "resolved and wont_fix items cannot be claimed."
internal const val CAPTURE_RUNTIME_EVIDENCE_DESCRIPTION =
    "Attach bounded local runtime evidence that you already have to a feedback item. " +
        "Stores a summary and optional local artifact path; raw logs and traces are not emitted in compact handoff. " +
        "It runs no collector; fixthis_collect_runtime_evidence gathers evidence from the device."
internal const val COLLECT_RUNTIME_EVIDENCE_DESCRIPTION =
    "Collect bounded local Android runtime evidence for a feedback item through an allowlisted preset. " +
        "Runs the preset's collectors on the device over ADB and links the results to the item. " +
        "Returns capture metadata only (status, attachment ids, warnings); " +
        "raw collector output remains in ignored local artifacts."
