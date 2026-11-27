package ca.weeklydeals.app.ui.techsafety

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.admin.DevicePolicyManager
import android.content.Context
import android.view.accessibility.AccessibilityManager

enum class MonitoringRight {
    ACCESSIBILITY,
    DEVICE_ADMIN,
}

data class DetectedAppRaw(
    val packageName: String,
    val label: String?,
)

data class DetectedMonitoringApp(
    val packageName: String,
    val displayLabel: String,
    val rights: Set<MonitoringRight>,
)

/**
 * Local, read-only detector for apps holding Accessibility Service or Device Admin rights (#96).
 * Uses only standard public Android APIs and never transmits or logs results.
 */
object MonitoringAppDetector {

    fun mapDetectedApps(
        accessibilityApps: List<DetectedAppRaw>,
        deviceAdminApps: List<DetectedAppRaw>,
        ownPackageName: String? = null,
    ): List<DetectedMonitoringApp> {
        val byPackage = linkedMapOf<String, Pair<String, MutableSet<MonitoringRight>>>()

        fun record(raw: DetectedAppRaw, right: MonitoringRight) {
            val pkg = raw.packageName.trim()
            if (pkg.isEmpty() || pkg == ownPackageName) return
            val cleanLabel = raw.label?.trim().orEmpty().ifEmpty { pkg }
            val existing = byPackage[pkg]
            if (existing == null) {
                byPackage[pkg] = cleanLabel to mutableSetOf(right)
            } else {
                val chosenLabel = if (existing.first == pkg && cleanLabel != pkg) cleanLabel else existing.first
                existing.second.add(right)
                byPackage[pkg] = chosenLabel to existing.second
            }
        }

        accessibilityApps.forEach { record(it, MonitoringRight.ACCESSIBILITY) }
        deviceAdminApps.forEach { record(it, MonitoringRight.DEVICE_ADMIN) }

        return byPackage.entries
            .map { (pkg, pair) ->
                DetectedMonitoringApp(
                    packageName = pkg,
                    displayLabel = pair.first,
                    rights = pair.second.toSet(),
                )
            }
            .sortedWith(compareBy<DetectedMonitoringApp> { it.displayLabel.lowercase() }.thenBy { it.packageName })
    }

    fun scan(context: Context): List<DetectedMonitoringApp> {
        val pm = context.packageManager
        val accessibilityRaw = runCatching {
            val am = context.getSystemService(AccessibilityManager::class.java)
            am?.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
                .orEmpty()
                .mapNotNull { info ->
                    val serviceInfo = info.resolveInfo?.serviceInfo ?: return@mapNotNull null
                    val pkg = serviceInfo.packageName ?: return@mapNotNull null
                    val label = runCatching {
                        serviceInfo.applicationInfo?.loadLabel(pm)?.toString()
                            ?: info.resolveInfo.loadLabel(pm)?.toString()
                    }.getOrNull()
                    DetectedAppRaw(pkg, label)
                }
        }.getOrDefault(emptyList())

        val adminRaw = runCatching {
            val dpm = context.getSystemService(DevicePolicyManager::class.java)
            dpm?.activeAdmins.orEmpty().map { component ->
                val pkg = component.packageName
                val label = runCatching {
                    val appInfo = pm.getApplicationInfo(pkg, 0)
                    pm.getApplicationLabel(appInfo).toString()
                }.getOrNull()
                DetectedAppRaw(pkg, label)
            }
        }.getOrDefault(emptyList())

        return mapDetectedApps(accessibilityRaw, adminRaw, ownPackageName = context.packageName)
    }
}
