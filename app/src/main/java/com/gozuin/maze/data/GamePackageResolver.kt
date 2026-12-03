package com.gozuin.maze.data

import android.content.Context
import android.content.Intent

object GamePackageResolver {
    private val knownPackages = listOf(
        "com.erolabs.kms.muvluvgg",
        "jp.co.fanzagames.muvluv_ggx_app.mod",
        "jp.co.fanzagames.muvluv_ggx_app"
    )

    fun chooseKnownPackage(installed: Set<String>): String? =
        knownPackages.firstOrNull { it in installed }

    fun matchesGameIdentity(packageName: String, label: String): Boolean {
        val normalizedPackage = packageName.lowercase()
        val normalizedLabel = label.lowercase()
        return normalizedPackage.contains("muvluv") ||
            normalizedPackage.contains("muv-luv") ||
            normalizedPackage.contains("maze") ||
            normalizedLabel.contains("少女庭园") ||
            normalizedLabel.contains("少女庭園") ||
            normalizedLabel.contains("muv-luv") ||
            normalizedLabel.contains("muv luv") ||
            normalizedLabel.contains("マブラヴ")
    }

    fun findLaunchablePackage(context: Context): String? {
        val pm = context.packageManager
        knownPackages.firstOrNull { pm.getLaunchIntentForPackage(it) != null }?.let { return it }

        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(launcherIntent, 0)
            .asSequence()
            .mapNotNull { info ->
                val packageName = info.activityInfo?.packageName ?: return@mapNotNull null
                if (packageName == context.packageName) return@mapNotNull null
                val label = info.loadLabel(pm).toString()
                packageName to label
            }
            .distinctBy { it.first }
            .firstOrNull { (packageName, label) -> matchesGameIdentity(packageName, label) }
            ?.first
    }
}

