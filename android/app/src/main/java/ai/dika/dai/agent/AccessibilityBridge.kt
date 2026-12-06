package ai.dika.dai.agent

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import ai.dika.dai.core.ActionKind
import ai.dika.dai.core.ActionSpec
import ai.dika.dai.core.ActionResultInput
import ai.dika.dai.core.Observation

/** What the browser screen last exposed. Used by the "read page" action. */
object BrowserBridge {
    @Volatile
    var pageText: String? = null

    @Volatile
    var currentUrl: String? = null

    fun reset() {
        pageText = null
        currentUrl = null
    }
}

/**
 * Single gate between the planner and the device.
 *
 * Every path here is a real platform API: accessibility gestures, intents and
 * global actions. Nothing reports success unless the platform call succeeded.
 */
object AccessibilityBridge {
    @Volatile
    private var service: DaiAccessibilityService? = null

    @Volatile
    private var reader: ScreenReader? = null

    val connected: Boolean get() = service != null

    fun attach(service: DaiAccessibilityService, reader: ScreenReader) {
        this.service = service
        this.reader = reader
    }

    fun detach(service: DaiAccessibilityService) {
        if (this.service === service) {
            this.service = null
            this.reader = null
        }
    }

    suspend fun observe(): Observation = withContext(Dispatchers.Main) {
        val active = reader
        if (active == null) {
            Observation(
                observationId = "unavailable",
                timestamp = System.currentTimeMillis(),
                sourceTypes = listOf("none"),
                limitations = listOf(
                    "the D.A.I accessibility service is off; enable it in Settings > Accessibility",
                ),
            )
        } else {
            runCatching { active.observe() }.getOrElse {
                Observation(
                    observationId = "error",
                    timestamp = System.currentTimeMillis(),
                    sourceTypes = listOf("accessibility"),
                    limitations = listOf("could not read the screen: ${it.message ?: "unknown error"}"),
                )
            }
        }
    }

    suspend fun editableTextFocus(): Boolean = withContext(Dispatchers.Main) {
        val active = reader ?: return@withContext false
        val rect = active.editableBounds() ?: return@withContext false
        active.focusInputAt(rect)
        delay(240)
        true
    }

    suspend fun execute(action: ActionSpec): ActionResultInput = withContext(Dispatchers.Main) {
        val ctx = service
        when (action.type) {
            ActionKind.Click -> {
                val rect = reader?.boundsFor(action.target) ?: return@withContext failed("target node ${action.target} is not on screen")
                if (ctx?.tap(rect.centerX(), rect.centerY()) == true) {
                    delay(350)
                    ActionResultInput("success", "tapped ${action.target}", changed = true)
                } else {
                    failed("the tap gesture was rejected")
                }
            }

            ActionKind.ClickText -> {
                val label = action.target ?: action.text ?: return@withContext failed("no text to look for")
                val observation = observe()
                val match = observation.texts.firstOrNull {
                    it.bounds != null && it.text.equals(label, ignoreCase = true)
                } ?: observation.texts.firstOrNull {
                    it.bounds != null && it.text.contains(label, ignoreCase = true)
                } ?: return@withContext failed("\"$label\" is not visible on this screen")
                val bounds = match.bounds!!
                if (ctx?.tap(bounds.left + bounds.width / 2, bounds.top + bounds.height / 2) == true) {
                    delay(350)
                    ActionResultInput("success", "tapped \"${match.text}\"", changed = true)
                } else {
                    failed("the tap gesture was rejected")
                }
            }

            ActionKind.SetText -> {
                val text = action.text ?: action.value ?: return@withContext failed("no text was provided")
                val focused = editableTextFocus()
                val typed = ctx?.setText(text) == true
                if (typed) {
                    delay(200)
                    ActionResultInput("success", "typed ${text.length} characters", changed = true)
                } else {
                    failed(
                        if (focused) "no editable field accepted the text" else "no editable field was found"
                    )
                }
            }

            ActionKind.Scroll -> {
                val forward = action.direction?.lowercase() != "back" && action.direction?.lowercase() != "up"
                if (ctx?.scroll(forward) == true) {
                    delay(400)
                    ActionResultInput("success", if (forward) "scrolled forward" else "scrolled back", changed = true)
                } else {
                    failed("the current screen did not scroll")
                }
            }

            ActionKind.Back -> {
                if (ctx?.pressBack() == true) {
                    delay(400)
                    ActionResultInput("success", "pressed back", changed = true)
                } else {
                    failed("the back action was rejected")
                }
            }

            ActionKind.Home -> {
                if (ctx?.pressHome() == true) {
                    delay(400)
                    ActionResultInput("success", "went home", changed = true)
                } else {
                    failed("the home action was rejected")
                }
            }

            ActionKind.OpenApp -> {
                val query = action.packageName ?: action.target ?: action.text
                if (query.isNullOrBlank()) return@withContext failed("no app was named")
                if (ctx == null) return@withContext failed("accessibility service is off")
                val resolved = resolveApp(ctx, query)
                    ?: return@withContext failed("no installed app matches \"$query\"")
                val intent = ctx.packageManager.getLaunchIntentForPackage(resolved)
                    ?: return@withContext failed("$resolved has no launchable activity")
                ctx.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                delay(900)
                ActionResultInput("success", "launched $resolved", changed = true)
            }

            ActionKind.OpenUrl -> {
                val url = action.url ?: action.value ?: action.target
                if (url.isNullOrBlank()) return@withContext failed("no URL was provided")
                if (ctx == null) return@withContext failed("accessibility service is off")
                val uri = runCatching { Uri.parse(url) }.getOrNull()
                if (uri == null || (uri.scheme != "http" && uri.scheme != "https")) {
                    return@withContext failed("only http and https links can be opened")
                }
                runCatching {
                    ctx.startActivity(
                        Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }.getOrElse { return@withContext failed("no app can open $url") }
                delay(900)
                ActionResultInput("success", "opened $url", changed = true)
            }

            ActionKind.Wait -> {
                val millis = (action.value?.toLongOrNull() ?: 1_000L).coerceIn(200L, 10_000L)
                delay(millis)
                ActionResultInput("success", "waited ${millis}ms", changed = false)
            }

            ActionKind.ExtractPage -> {
                val text = BrowserBridge.pageText
                if (text.isNullOrBlank()) {
                    failed("no page text is available; open a page in the Browser tab first")
                } else {
                    ActionResultInput("success", text.take(MAX_PAGE_CHARS), changed = false)
                }
            }

            else -> failed("${action.type.name} is handled by the agent loop")
        }
    }

    fun accessibilitySettingsIntent(): Intent =
        Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    private fun resolveApp(ctx: android.content.Context, query: String): String? {
        val pm = ctx.packageManager
        if (query.contains('.')) {
            val direct = pm.getLaunchIntentForPackage(query)
            if (direct != null) return query
        }
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        @Suppress("DEPRECATION")
        val activities = pm.queryIntentActivities(launcher, 0)
        val needle = query.lowercase()
        val exact = activities.firstOrNull {
            it.loadLabel(pm).toString().lowercase() == needle || it.activityInfo.packageName.lowercase() == needle
        }
        val partial = activities.firstOrNull {
            it.loadLabel(pm).toString().lowercase().contains(needle) ||
                it.activityInfo.packageName.lowercase().contains(needle)
        }
        return (exact ?: partial)?.activityInfo?.packageName
    }

    private fun failed(detail: String) = ActionResultInput("failed", detail, changed = false)

    private const val MAX_PAGE_CHARS = 3_000
}
