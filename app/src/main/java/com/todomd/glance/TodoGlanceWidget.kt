package com.todomd.glance

import android.content.Context
import android.content.Intent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.background
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextDecoration
import androidx.glance.text.TextStyle
import com.todomd.Fmt
import com.todomd.Folder
import com.todomd.MainActivity
import com.todomd.R
import com.todomd.Store
import com.todomd.Task
import com.todomd.TaskActivity
import java.time.LocalDate

val KEY_IS_DONE = booleanPreferencesKey("is_done")
val PARAM_TASK_ID = ActionParameters.Key<String>("id")
val PARAM_TODAY = ActionParameters.Key<Boolean>("today")
val PARAM_IS_DONE = ActionParameters.Key<Boolean>("is_done")

class TodoGlanceWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent {
            val prefs = currentState<androidx.datastore.preferences.core.Preferences>()
            val isDone = prefs[KEY_IS_DONE] ?: false
            val store = Store(context)
            val items: List<Task> = if (isDone) {
                store.all(Folder.DONE).sortedByDescending { it.completed ?: java.time.LocalDateTime.MIN }
            } else {
                store.plannedSorted()
            }

            Box(
                modifier = GlanceModifier
                    .fillMaxSize()
                    .background(Color(0xFF1B, 0x1B, 0x1D))
                    .cornerRadius(16.dp)
                    .padding(8.dp)
            ) {
                Column(modifier = GlanceModifier.fillMaxSize()) {
                    Row(
                        modifier = GlanceModifier.fillMaxWidth().height(44.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Image(
                            provider = ImageProvider(R.drawable.ic_check),
                            contentDescription = "App Icon",
                            modifier = GlanceModifier
                                .size(24.dp)
                                .clickable(actionStartActivity<MainActivity>())
                        )
                        Spacer(modifier = GlanceModifier.width(8.dp))
                        Text(
                            text = if (isDone) "Завершено" else "Запланировано",
                            style = TextStyle(
                                color = androidx.glance.unit.ColorProvider(Color(0xFFE6, 0xE6, 0xE6)),
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            modifier = GlanceModifier
                                .defaultWeight()
                                .clickable(actionStartActivity<MainActivity>())
                        )
                        Image(
                            provider = ImageProvider(R.drawable.ic_swap),
                            contentDescription = "Switch",
                            modifier = GlanceModifier
                                .size(36.dp)
                                .padding(6.dp)
                                .clickable(actionRunCallback<SwitchModeAction>())
                        )
                        Image(
                            provider = ImageProvider(R.drawable.ic_refresh),
                            contentDescription = "Refresh",
                            modifier = GlanceModifier
                                .size(36.dp)
                                .padding(6.dp)
                                .clickable(actionRunCallback<RefreshAction>())
                        )
                        Image(
                            provider = ImageProvider(R.drawable.ic_add),
                            contentDescription = "Add",
                            modifier = GlanceModifier
                                .size(36.dp)
                                .padding(6.dp)
                                .clickable(actionStartActivity<TaskActivity>(actionParametersOf(PARAM_TODAY to true)))
                        )
                    }

                    Spacer(modifier = GlanceModifier.height(4.dp))

                    if (items.isEmpty()) {
                        Box(
                            modifier = GlanceModifier.fillMaxSize().defaultWeight(),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (isDone) "Нет завершённых задач" else "Нет запланированных задач",
                                style = TextStyle(
                                    color = androidx.glance.unit.ColorProvider(Color(0x9A, 0xA0, 0xA6)),
                                    fontSize = 14.sp
                                )
                            )
                        }
                    } else {
                        LazyColumn(modifier = GlanceModifier.fillMaxSize().defaultWeight()) {
                            items(items) { task ->
                                val due = task.due
                                val overdue = due != null && due.isBefore(LocalDate.now())
                                val subText = buildString {
                                    append("Задачи")
                                    if (task.steps.isNotEmpty()) {
                                        append(" · ✓ ${task.steps.count { it.done }}/${task.steps.size}")
                                    }
                                    if (due != null) {
                                        append(" · ").append(Fmt.date(due))
                                    }
                                    val c = task.completed
                                    if (isDone && c != null) {
                                        append(" · Выполнено: ").append(Fmt.dateTime(c))
                                    }
                                }

                                Row(
                                    modifier = GlanceModifier
                                        .fillMaxWidth()
                                        .padding(vertical = 4.dp, horizontal = 2.dp)
                                        .clickable(
                                            actionStartActivity<TaskActivity>(
                                                actionParametersOf(PARAM_TASK_ID to task.id)
                                            )
                                        ),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Image(
                                        provider = ImageProvider(if (isDone) R.drawable.circle_done else R.drawable.ring),
                                        contentDescription = "Check",
                                        modifier = GlanceModifier
                                            .size(36.dp)
                                            .padding(6.dp)
                                            .clickable(
                                                actionRunCallback<ToggleCompleteAction>(
                                                    actionParametersOf(
                                                        PARAM_TASK_ID to task.id,
                                                        PARAM_IS_DONE to isDone
                                                    )
                                                )
                                            )
                                    )
                                    Spacer(modifier = GlanceModifier.width(4.dp))
                                    Column(modifier = GlanceModifier.defaultWeight()) {
                                        Text(
                                            text = task.title,
                                            maxLines = 1,
                                            style = TextStyle(
                                                color = androidx.glance.unit.ColorProvider(
                                                    if (isDone) Color(0x9A, 0xA0, 0xA6) else Color(0xFFE6, 0xE6, 0xE6)
                                                ),
                                                fontSize = 15.sp,
                                                textDecoration = if (isDone) TextDecoration.LineThrough else TextDecoration.None
                                            )
                                        )
                                        Text(
                                            text = subText,
                                            maxLines = 1,
                                            style = TextStyle(
                                                color = androidx.glance.unit.ColorProvider(
                                                    if (overdue) Color(0xF2, 0x8B, 0x82) else Color(0x9A, 0xA0, 0xA6)
                                                ),
                                                fontSize = 12.sp
                                            )
                                        )
                                    }
                                    if (task.repeat != null) {
                                        Image(
                                            provider = ImageProvider(R.drawable.ic_repeat),
                                            contentDescription = "Repeat",
                                            modifier = GlanceModifier.size(18.dp).padding(2.dp)
                                        )
                                    }
                                    Image(
                                        provider = ImageProvider(if (task.starred) R.drawable.ic_star_filled else R.drawable.ic_star),
                                        contentDescription = "Star",
                                        modifier = GlanceModifier
                                            .size(36.dp)
                                            .padding(6.dp)
                                            .clickable(
                                                actionRunCallback<ToggleStarAction>(
                                                    actionParametersOf(PARAM_TASK_ID to task.id)
                                                )
                                            )
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

class TodoGlanceWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TodoGlanceWidget()
}

class SwitchModeAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        updateAppWidgetState(context, glanceId) { prefs ->
            val cur = prefs[KEY_IS_DONE] ?: false
            prefs[KEY_IS_DONE] = !cur
        }
        TodoGlanceWidget().update(context, glanceId)
    }
}

class RefreshAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        TodoGlanceWidget().update(context, glanceId)
    }
}

class ToggleCompleteAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val id = parameters[PARAM_TASK_ID] ?: return
        val isDone = parameters[PARAM_IS_DONE] ?: false
        val store = Store(context)
        if (isDone) store.restore(id) else store.complete(id)
        TodoGlanceWidget().update(context, glanceId)
    }
}

class ToggleStarAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val id = parameters[PARAM_TASK_ID] ?: return
        val store = Store(context)
        store.toggleStar(id)
        TodoGlanceWidget().update(context, glanceId)
    }
}
