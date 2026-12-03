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

    fun findLaunchablePackage(context: Context): String? {
        val pm = context.packageManager
        knownPackages.firstOrNull { pm.getLaunchIntentForPackage(it) != null }?.let { return it }

        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(launcherIntent, 0)
            .asSequence()
            .mapNotNull { it.activityInfo?.packageName }
            .distinct()
            .firstOrNull { packageName ->
                val normalized = packageName.lowercase()
                normalized.contains("muvluv") || normalized.contains("muv-luv")
            }
    }
}

