package com.hardlinecoding.dailydriver.data

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class DashboardWidget(
    val id: String,
    val label: String,
    val description: String,
    val defaultEnabled: Boolean = true,
) {
    TIME(
        id = "time",
        label = "Time",
        description = "Live digital clock",
    ),
    DATE(
        id = "date",
        label = "Date",
        description = "Current day and calendar date",
    ),
    WEATHER(
        id = "weather",
        label = "Weather",
        description = "Temperature and full weather conditions",
    ),
    NOTIFICATIONS(
        id = "notifications",
        label = "General Notifications",
        description = "Recent alerts with messages pinned first",
    ),
    CALENDAR(
        id = "calendar",
        label = "Calendar Updates",
        description = "Upcoming schedule events and reminders",
    ),
    NOTES(
        id = "notes",
        label = "Notes",
        description = "Quick glance at your latest notes",
    );

    companion object {
        fun fromId(id: String): DashboardWidget? = entries.firstOrNull { it.id == id }
    }
}

data class DashboardConfig(
    val widgetOrder: List<DashboardWidget> = DEFAULT_ORDER,
    val enabledWidgets: Set<DashboardWidget> = DEFAULT_ENABLED,
) {
    val activeWidgets: List<DashboardWidget>
        get() = normalizedOrder.filter { it in enabledWidgets }

    val normalizedOrder: List<DashboardWidget>
        get() {
            val seen = LinkedHashSet<DashboardWidget>(widgetOrder)
            seen.addAll(DashboardWidget.entries)
            return seen.toList()
        }

    fun isEnabled(widget: DashboardWidget): Boolean = widget in enabledWidgets

    fun setWidgetEnabled(widget: DashboardWidget, enabled: Boolean): DashboardConfig {
        val next = if (enabled) enabledWidgets + widget else enabledWidgets - widget
        return copy(widgetOrder = normalizedOrder, enabledWidgets = next)
    }

    fun toggleWidget(widget: DashboardWidget): DashboardConfig =
        setWidgetEnabled(widget, !isEnabled(widget))

    fun moveWidget(widget: DashboardWidget, delta: Int): DashboardConfig {
        val list = normalizedOrder.toMutableList()
        val index = list.indexOf(widget)
        if (index < 0) return this
        val target = (index + delta).coerceIn(0, list.lastIndex)
        if (target == index) return this
        list.removeAt(index)
        list.add(target, widget)
        return copy(widgetOrder = list)
    }

    fun isDefault(): Boolean =
        normalizedOrder == DEFAULT_ORDER && enabledWidgets == DEFAULT_ENABLED

    fun serializeOrder(): String = normalizedOrder.joinToString(",") { it.id }

    fun serializeEnabled(): String =
        normalizedOrder.filter { it in enabledWidgets }.joinToString(",") { it.id }

    companion object {
        val DEFAULT_ORDER: List<DashboardWidget> = listOf(
            DashboardWidget.TIME,
            DashboardWidget.DATE,
            DashboardWidget.WEATHER,
            DashboardWidget.NOTIFICATIONS,
            DashboardWidget.CALENDAR,
            DashboardWidget.NOTES,
        )

        val DEFAULT_ENABLED: Set<DashboardWidget> =
            DashboardWidget.entries.filter { it.defaultEnabled }.toSet()

        fun default(): DashboardConfig = DashboardConfig(DEFAULT_ORDER, DEFAULT_ENABLED)

        fun deserialize(orderRaw: String?, enabledRaw: String?): DashboardConfig {
            val parsedOrder = orderRaw
                ?.split(',')
                ?.mapNotNull { DashboardWidget.fromId(it.trim()) }
                ?.distinct()
                ?.takeIf { it.isNotEmpty() }
                ?: DEFAULT_ORDER

            val fullOrder = LinkedHashSet(parsedOrder).apply {
                addAll(DashboardWidget.entries)
            }.toList()

            val parsedEnabled = if (enabledRaw == null) {
                DEFAULT_ENABLED
            } else if (enabledRaw.isBlank()) {
                emptySet()
            } else {
                enabledRaw
                    .split(',')
                    .mapNotNull { DashboardWidget.fromId(it.trim()) }
                    .toSet()
            }

            return DashboardConfig(
                widgetOrder = fullOrder,
                enabledWidgets = parsedEnabled,
            )
        }
    }
}

object DashboardConfigRepository {
    private const val PREFS_NAME = "dailydriver_dashboard_config"
    private const val KEY_WIDGET_ORDER = "widget_order"
    private const val KEY_ENABLED_WIDGETS = "enabled_widgets"

    private val lock = Any()
    private var prefs: SharedPreferences? = null
    private var initialized = false

    private val _config = MutableStateFlow(DashboardConfig.default())
    val config: StateFlow<DashboardConfig> = _config.asStateFlow()

    val currentConfig: DashboardConfig
        get() = _config.value

    fun init(context: Context) {
        synchronized(lock) {
            if (initialized) return
            val sharedPrefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            prefs = sharedPrefs
            initialized = true
            val orderRaw = sharedPrefs.getString(KEY_WIDGET_ORDER, null)
            val enabledRaw = if (sharedPrefs.contains(KEY_ENABLED_WIDGETS)) {
                sharedPrefs.getString(KEY_ENABLED_WIDGETS, "")
            } else {
                null
            }
            _config.value = DashboardConfig.deserialize(orderRaw, enabledRaw)
        }
    }

    fun update(transform: (DashboardConfig) -> DashboardConfig): DashboardConfig {
        synchronized(lock) {
            val next = transform(_config.value)
            _config.value = next
            prefs?.edit {
                putString(KEY_WIDGET_ORDER, next.serializeOrder())
                putString(KEY_ENABLED_WIDGETS, next.serializeEnabled())
            }
            return next
        }
    }

    fun resetToDefault(): DashboardConfig = update { DashboardConfig.default() }
}
