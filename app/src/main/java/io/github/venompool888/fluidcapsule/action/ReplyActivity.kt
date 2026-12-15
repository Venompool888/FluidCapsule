package io.github.venompool888.fluidcapsule.action

import android.app.Notification
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.Context
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.core.graphics.drawable.toDrawable
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.venompool888.fluidcapsule.R
import io.github.venompool888.fluidcapsule.overlay.AppVisualStyleResolver
import io.github.venompool888.fluidcapsule.publisher.CapsuleCoordinator
import io.github.venompool888.fluidcapsule.settings.ThemeMode
import io.github.venompool888.fluidcapsule.settings.UserSettings
import io.github.venompool888.fluidcapsule.ui.components.AppIconBadge
import io.github.venompool888.fluidcapsule.ui.motion.Motion
import io.github.venompool888.fluidcapsule.ui.motion.applyNativeRefreshRate
import io.github.venompool888.fluidcapsule.ui.motion.performConfirmHaptic
import io.github.venompool888.fluidcapsule.ui.motion.performTickHaptic
import io.github.venompool888.fluidcapsule.ui.motion.pressScale
import io.github.venompool888.fluidcapsule.ui.motion.rememberReducedMotion
import io.github.venompool888.fluidcapsule.ui.theme.FluidCapsuleTheme
import io.github.venompool888.fluidcapsule.ui.withFluidThemeMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean

class ReplyActivity : ComponentActivity() {
    private var themeModeState by mutableStateOf(ThemeMode.SYSTEM)
    private var dynamicColorState by mutableStateOf(false)
    private val sendInFlight = AtomicBoolean(false)

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(newBase.withFluidThemeMode())
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.applyNativeRefreshRate(this)
        configureWindow()

        themeModeState = UserSettings.themeMode(this)
        dynamicColorState = UserSettings.dynamicColorEnabled(this)

        val conversationTitle = intent.getStringExtra(EXTRA_CONVERSATION_TITLE)
            .orEmpty()
            .ifBlank { getString(R.string.reply_fallback_conversation) }
        val sourceLabel = intent.getStringExtra(EXTRA_SOURCE_LABEL)
            .orEmpty()
            .ifBlank { getString(R.string.reply_fallback_app) }
        val sourcePackage = intent.getStringExtra(EXTRA_SOURCE_PACKAGE).orEmpty().trim()
        val originalMessage = intent.getStringExtra(EXTRA_ORIGINAL_MESSAGE)
            .orEmpty()
            .ifBlank { getString(R.string.reply_fallback_message) }
        val smartReplies = intent.getStringArrayListExtra(EXTRA_SMART_REPLIES)
            .orEmpty()
            .filter { it.isNotBlank() }
            .take(3)

        setContent {
            FluidCapsuleTheme(
                themeMode = themeModeState,
                dynamicColor = dynamicColorState,
            ) {
                ReplySheetContent(
                    conversationTitle = conversationTitle,
                    sourceLabel = sourceLabel,
                    sourcePackage = sourcePackage,
                    originalMessage = originalMessage,
                    smartReplies = smartReplies,
                    onSendReply = ::sendReply,
                    onClose = ::finishWithoutTransition,
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        window.applyNativeRefreshRate(this)
        themeModeState = UserSettings.themeMode(this)
        dynamicColorState = UserSettings.dynamicColorEnabled(this)
    }

    private fun configureWindow() {
        window.setBackgroundDrawable(AndroidColor.TRANSPARENT.toDrawable())
        window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        window.attributes = window.attributes.apply { dimAmount = 0.42f }
        @Suppress("DEPRECATION")
        window.setSoftInputMode(
            WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or
                WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE,
        )
    }

    private fun finishWithoutTransition() {
        if (isFinishing) return
        finish()
        if (Build.VERSION.SDK_INT >= 34) {
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
        }
    }

    private fun sendReply(rawText: String): Boolean {
        val text = rawText.trim()
        if (text.isEmpty()) return false
        if (!sendInFlight.compareAndSet(false, true)) return false

        val sourceAction = sourceAction()
        val remoteInputs = sourceAction?.remoteInputs.orEmpty()
        if (sourceAction == null || remoteInputs.isEmpty()) {
            sendInFlight.set(false)
            Toast.makeText(this, getString(R.string.reply_action_expired), Toast.LENGTH_SHORT).show()
            return false
        }

        val results = Bundle().apply { putCharSequence(remoteInputs.first().resultKey, text) }
        val fillInIntent = Intent()
        RemoteInput.addResultsToIntent(remoteInputs, fillInIntent, results)
        return try {
            sourceAction.actionIntent.send(this, 0, fillInIntent)
            CapsuleCoordinator.consume(this, intent.getStringExtra(EXTRA_EVENT_ID))
            finishWithoutTransition()
            true
        } catch (_: PendingIntent.CanceledException) {
            sendInFlight.set(false)
            Toast.makeText(this, getString(R.string.reply_action_expired), Toast.LENGTH_SHORT).show()
            false
        } catch (_: SecurityException) {
            sendInFlight.set(false)
            Toast.makeText(this, getString(R.string.reply_action_expired), Toast.LENGTH_SHORT).show()
            false
        }
    }

    private fun sourceAction(): Notification.Action? = if (Build.VERSION.SDK_INT >= 33) {
        intent.getParcelableExtra(EXTRA_SOURCE_ACTION, Notification.Action::class.java)
    } else {
        @Suppress("DEPRECATION")
        intent.getParcelableExtra(EXTRA_SOURCE_ACTION)
    }

    companion object {
        const val ACTION_REPLY = "io.github.venompool888.fluidcapsule.action.REPLY"
        const val EXTRA_SOURCE_ACTION = "source_action"
        const val EXTRA_CONVERSATION_TITLE = "conversation_title"
        const val EXTRA_SOURCE_LABEL = "source_label"
        const val EXTRA_SOURCE_PACKAGE = "source_package"
        const val EXTRA_EVENT_ID = "event_id"
        const val EXTRA_ORIGINAL_MESSAGE = "original_message"
        const val EXTRA_SMART_REPLIES = "smart_replies"
    }
}

@Composable
private fun ReplySheetContent(
    conversationTitle: String,
    sourceLabel: String,
    sourcePackage: String,
    originalMessage: String,
    smartReplies: List<String>,
    onSendReply: (String) -> Boolean,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val scheme = MaterialTheme.colorScheme
    val reducedMotion = rememberReducedMotion()
    val focusRequester = remember { FocusRequester() }

    var replyText by rememberSaveable { mutableStateOf("") }
    var isSending by remember { mutableStateOf(false) }
    var visible by remember { mutableStateOf(reducedMotion) }
    var isDismissing by remember { mutableStateOf(false) }

    val resolvedAccentArgb by produceState<Int?>(initialValue = null, sourcePackage) {
        if (sourcePackage.isBlank()) {
            value = null
        } else {
            value = withContext(Dispatchers.IO) {
                runCatching {
                    AppVisualStyleResolver.resolve(context, sourcePackage).palette.primaryColor
                }.getOrNull()
            }
        }
    }

    val isDarkSurface = scheme.surface.luminance() < 0.5f
    val accentColor = remember(resolvedAccentArgb, isDarkSurface, scheme.primary) {
        val raw = resolvedAccentArgb?.let { Color(it) } ?: return@remember scheme.primary
        if (isDarkSurface) {
            raw
        } else {
            // Keep light-theme action buttons legible by darkening overly bright OLED accents.
            val lum = raw.luminance()
            if (lum > 0.45f) scheme.primary else raw
        }
    }
    val onAccentColor = remember(accentColor) {
        if (accentColor.luminance() > 0.5f) Color(0xFF0A0F1A) else Color.White
    }

    fun triggerDismiss() {
        if (isDismissing) return
        isDismissing = true
        visible = false
    }

    fun submit(text: String) {
        if (isSending || isDismissing || text.isBlank()) return
        isSending = true
        val accepted = onSendReply(text)
        if (!accepted) {
            isSending = false
        }
    }

    BackHandler(enabled = !isDismissing) {
        triggerDismiss()
    }

    LaunchedEffect(Unit) {
        if (!reducedMotion) {
            visible = true
        }
        delay(120L)
        runCatching { focusRequester.requestFocus() }
    }

    LaunchedEffect(isDismissing, reducedMotion) {
        if (isDismissing) {
            if (!reducedMotion) {
                delay(140L)
            }
            onClose()
        }
    }

    val sheetAlpha by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = Motion.specOrSnap(reducedMotion, if (visible) Motion.Smooth else Motion.Snappy),
        label = "reply_sheet_alpha",
    )
    val sheetScale by animateFloatAsState(
        targetValue = if (visible) 1f else 0.94f,
        animationSpec = Motion.specOrSnap(reducedMotion, Motion.Smooth),
        label = "reply_sheet_scale",
    )

    val safeInsets = WindowInsets.safeDrawing.asPaddingValues()
    val backdropInteraction = remember { MutableInteractionSource() }
    val sheetInteraction = remember { MutableInteractionSource() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clickable(
                interactionSource = backdropInteraction,
                indication = null,
                onClick = ::triggerDismiss,
            )
            .imePadding()
            .padding(safeInsets)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 520.dp)
                .graphicsLayer {
                    alpha = sheetAlpha
                    scaleX = sheetScale
                    scaleY = sheetScale
                }
                .clickable(
                    interactionSource = sheetInteraction,
                    indication = null,
                    onClick = {},
                ),
            shape = RoundedCornerShape(28.dp),
            color = scheme.surfaceContainerHigh,
            contentColor = scheme.onSurface,
            tonalElevation = 6.dp,
            shadowElevation = 12.dp,
            border = BorderStroke(1.dp, scheme.outlineVariant.copy(alpha = 0.45f)),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (sourcePackage.isNotBlank()) {
                        AppIconBadge(
                            packageName = sourcePackage,
                            label = sourceLabel,
                            size = 40.dp,
                            cornerRadius = 12.dp,
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.reply_header_fmt, conversationTitle),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = stringResource(R.string.reply_via_fmt, sourceLabel),
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    IconButton(
                        onClick = ::triggerDismiss,
                        modifier = Modifier.size(48.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.reply_close_desc),
                            tint = scheme.onSurfaceVariant,
                        )
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(R.string.reply_original_label),
                        style = MaterialTheme.typography.labelMedium,
                        color = scheme.onSurfaceVariant,
                    )
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = scheme.surfaceContainerLow,
                        contentColor = scheme.onSurface,
                    ) {
                        SelectionContainer {
                            Text(
                                text = originalMessage,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                            )
                        }
                    }
                }

                if (smartReplies.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = stringResource(R.string.reply_smart_label),
                            style = MaterialTheme.typography.labelMedium,
                            color = scheme.onSurfaceVariant,
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            smartReplies.forEach { reply ->
                                val chipInteraction = remember { MutableInteractionSource() }
                                AssistChip(
                                    enabled = !isSending && !isDismissing,
                                    onClick = {
                                        view.performTickHaptic()
                                        submit(reply)
                                    },
                                    interactionSource = chipInteraction,
                                    modifier = Modifier.pressScale(
                                        chipInteraction,
                                        enabled = !isSending && !isDismissing,
                                    ),
                                    colors = AssistChipDefaults.assistChipColors(
                                        containerColor = accentColor.copy(alpha = 0.14f),
                                        labelColor = accentColor,
                                    ),
                                    border = BorderStroke(1.dp, accentColor.copy(alpha = 0.30f)),
                                    label = {
                                        Text(
                                            text = reply,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    },
                                )
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = replyText,
                    onValueChange = { if (!isSending) replyText = it },
                    enabled = !isSending && !isDismissing,
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester),
                    placeholder = { Text(stringResource(R.string.reply_input_hint)) },
                    minLines = 1,
                    maxLines = 4,
                    shape = RoundedCornerShape(18.dp),
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Sentences,
                        imeAction = ImeAction.Send,
                    ),
                    keyboardActions = KeyboardActions(
                        onSend = {
                            if (replyText.isNotBlank()) {
                                view.performConfirmHaptic()
                                submit(replyText)
                            }
                        },
                    ),
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val cancelInteraction = remember { MutableInteractionSource() }
                    val sendInteraction = remember { MutableInteractionSource() }
                    val canSend = replyText.isNotBlank() && !isSending && !isDismissing

                    TextButton(
                        onClick = ::triggerDismiss,
                        enabled = !isDismissing,
                        interactionSource = cancelInteraction,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .pressScale(cancelInteraction, enabled = !isDismissing),
                    ) {
                        Text(
                            text = stringResource(R.string.common_cancel),
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                    Button(
                        onClick = {
                            view.performConfirmHaptic()
                            submit(replyText)
                        },
                        enabled = canSend,
                        interactionSource = sendInteraction,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = accentColor,
                            contentColor = onAccentColor,
                        ),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                        modifier = Modifier
                            .weight(1.6f)
                            .heightIn(min = 48.dp)
                            .pressScale(sendInteraction, enabled = canSend),
                    ) {
                        Text(
                            text = stringResource(R.string.reply_send_btn),
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }
        }
    }
}
