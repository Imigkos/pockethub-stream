package com.pockethub.launcher.platform

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class InstalledApp(val component: String, val label: String, val icon: ImageBitmap?)
class AppCatalog(private val context: Context) {
    @Suppress("DEPRECATION")
    suspend fun load(): List<InstalledApp> = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            .filter { it.activityInfo.packageName != context.packageName }
            .map { result ->
                InstalledApp(ComponentName(result.activityInfo.packageName, result.activityInfo.name).flattenToString(),
                    result.loadLabel(pm).toString(), runCatching { result.loadIcon(pm).toBitmap(96, 96).asImageBitmap() }.getOrNull())
            }.distinctBy { it.component }.sortedBy { it.label.lowercase() }
    }
    fun launch(component: String) {
        val name = ComponentName.unflattenFromString(component) ?: error("Invalid app entry")
        context.startActivity(Intent.makeMainActivity(name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
