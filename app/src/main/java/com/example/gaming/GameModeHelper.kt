package com.example.gaming

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build

data class GamePackageInfo(
    val packageName: String,
    val label: String,
    val regionLabel: String,
    val isInstalled: Boolean,
    val isCodmVariant: Boolean
)

/**
 * Detects Call of Duty Mobile regional editions and user-selectable launcher apps
 * strictly using Manifest <queries> declarations (no QUERY_ALL_PACKAGES).
 */
object GameModeHelper {
    private val codmVariants = listOf(
        Triple("com.activision.callofduty.shooter", "Call of Duty: Mobile", "Global"),
        Triple("com.garena.game.codm", "Call of Duty: Mobile", "Garena (SEA/TW)"),
        Triple("com.tencent.tmgp.kr.codm", "Call of Duty: Mobile", "Korea"),
        Triple("com.vng.codmvn", "Call of Duty: Mobile", "Vietnam")
    )

    fun detectCodmInstallations(context: Context): List<GamePackageInfo> {
        val pm = context.packageManager
        return codmVariants.map { (pkg, title, region) ->
            val installed = isPackageInstalled(pm, pkg)
            GamePackageInfo(
                packageName = pkg,
                label = title,
                regionLabel = region,
                isInstalled = installed,
                isCodmVariant = true
            )
        }
    }

    fun queryInstalledLauncherApps(context: Context): List<GamePackageInfo> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(intent, 0)
        }
        val codmSet = codmVariants.map { it.first }.toSet()
        return resolved
            .mapNotNull { info ->
                val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
                if (pkg == context.packageName) return@mapNotNull null
                val label = info.loadLabel(pm).toString()
                GamePackageInfo(
                    packageName = pkg,
                    label = label,
                    regionLabel = if (pkg in codmSet) "CODM" else "Installed App",
                    isInstalled = true,
                    isCodmVariant = pkg in codmSet
                )
            }
            .distinctBy { it.packageName }
            .sortedWith(compareByDescending<GamePackageInfo> { it.isCodmVariant }.thenBy { it.label.lowercase() })
    }

    fun launchGame(context: Context, packageName: String): Boolean {
        val launchIntent = context.packageManager.getLaunchIntentForPackage(packageName) ?: return false
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching {
            context.startActivity(launchIntent)
            true
        }.getOrDefault(false)
    }

    private fun isPackageInstalled(pm: PackageManager, packageName: String): Boolean {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(packageName, 0)
            }
            true
        }.getOrDefault(false)
    }
}
