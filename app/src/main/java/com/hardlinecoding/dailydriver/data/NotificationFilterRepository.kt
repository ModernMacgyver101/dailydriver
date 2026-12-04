package com.hardlinecoding.dailydriver.data

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Controls which installed apps are permitted to display notifications on the glasses HUD.
 *
 * - When [allowByDefault] is `true` (default), all apps are allowed except those in [blockedPackages].
 * - When [allowByDefault] is `false` (explicit allowlist, e.g. after tapping "None" or "Messages Only"),
 *   only apps in [allowedPackages] are allowed.
 */
data class NotificationAppFilterConfig(
    val allowByDefault: Boolean = true,
    val blockedPackages: Set<String> = emptySet(),
    val allowedPackages: Set<String> = emptySet(),
) {
    fun isPackageAllowed(packageName: String): Boolean = if (allowByDefault) {
        packageName !in blockedPackages
    } else {
        packageName in allowedPackages
    }

    fun setPackageAllowed(packageName: String, allowed: Boolean): NotificationAppFilterConfig {
        return if (allowByDefault) {
            val nextBlocked = if (allowed) blockedPackages - packageName else blockedPackages + packageName
            copy(blockedPackages = nextBlocked)
        } else {
            val nextAllowed = if (allowed) allowedPackages + packageName else allowedPackages - packageName
            copy(allowedPackages = nextAllowed)
        }
    }

    fun summaryLabel(installedCount: Int? = null): String = when {
        allowByDefault && blockedPackages.isEmpty() -> "All apps allowed"
        allowByDefault -> {
            val count = blockedPackages.size
            if (installedCount != null && installedCount >= count) {
                "${installedCount - count} of $installedCount apps allowed"
            } else {
                "All apps except $count muted"
            }
        }
        allowedPackages.isEmpty() -> "No apps allowed (muted)"
        else -> {
            val count = allowedPackages.size
            if (installedCount != null) {
                "$count of $installedCount apps allowed"
            } else {
                "$count ${if (count == 1) "app" else "apps"} allowed"
            }
        }
    }

    companion object {
        fun allowAll(): NotificationAppFilterConfig = NotificationAppFilterConfig(
            allowByDefault = true,
            blockedPackages = emptySet(),
            allowedPackages = emptySet(),
        )

        fun allowNone(): NotificationAppFilterConfig = NotificationAppFilterConfig(
            allowByDefault = false,
            blockedPackages = emptySet(),
            allowedPackages = emptySet(),
        )

        fun allowOnly(packages: Set<String>): NotificationAppFilterConfig = NotificationAppFilterConfig(
            allowByDefault = false,
            blockedPackages = emptySet(),
            allowedPackages = packages,
        )
    }
}

object NotificationFilterRepository {
    private const val PREFS_NAME = "dailydriver_notification_filter"
    private const val KEY_ALLOW_BY_DEFAULT = "allow_by_default"
    private const val KEY_BLOCKED_PACKAGES = "blocked_packages"
    private const val KEY_ALLOWED_PACKAGES = "allowed_packages"

    private val lock = Any()
    private var prefs: SharedPreferences? = null
    private var initialized = false

    private val _config = MutableStateFlow(NotificationAppFilterConfig.allowAll())
    val config: StateFlow<NotificationAppFilterConfig> = _config.asStateFlow()

    val currentConfig: NotificationAppFilterConfig
        get() = _config.value

    fun init(context: Context) {
        synchronized(lock) {
            if (initialized) return
            val sharedPrefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            prefs = sharedPrefs
            initialized = true

            val allowByDefault = sharedPrefs.getBoolean(KEY_ALLOW_BY_DEFAULT, true)
            val blocked = sharedPrefs.getStringSet(KEY_BLOCKED_PACKAGES, emptySet())?.toSet() ?: emptySet()
            val allowed = sharedPrefs.getStringSet(KEY_ALLOWED_PACKAGES, emptySet())?.toSet() ?: emptySet()
            _config.value = NotificationAppFilterConfig(
                allowByDefault = allowByDefault,
                blockedPackages = blocked,
                allowedPackages = allowed,
            )
        }
    }

    fun isPackageAllowed(packageName: String): Boolean = _config.value.isPackageAllowed(packageName)

    fun setPackageAllowed(packageName: String, allowed: Boolean): NotificationAppFilterConfig =
        update { it.setPackageAllowed(packageName, allowed) }

    fun allowAll(): NotificationAppFilterConfig =
        update { NotificationAppFilterConfig.allowAll() }

    fun allowNone(): NotificationAppFilterConfig =
        update { NotificationAppFilterConfig.allowNone() }

    fun allowOnly(packages: Set<String>): NotificationAppFilterConfig =
        update { NotificationAppFilterConfig.allowOnly(packages) }

    private fun update(transform: (NotificationAppFilterConfig) -> NotificationAppFilterConfig): NotificationAppFilterConfig {
        synchronized(lock) {
            val next = transform(_config.value)
            _config.value = next
            prefs?.edit {
                putBoolean(KEY_ALLOW_BY_DEFAULT, next.allowByDefault)
                putStringSet(KEY_BLOCKED_PACKAGES, HashSet(next.blockedPackages))
                putStringSet(KEY_ALLOWED_PACKAGES, HashSet(next.allowedPackages))
            }
            return next
        }
    }

    internal fun resetForTesting(config: NotificationAppFilterConfig = NotificationAppFilterConfig.allowAll()) {
        synchronized(lock) {
            prefs = null
            initialized = false
            _config.value = config
        }
    }
}
