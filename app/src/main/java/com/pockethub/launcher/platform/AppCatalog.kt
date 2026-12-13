package com.pockethub.launcher.platform

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext

data class InstalledApp(val component: String, val label: String, val icon: ImageBitmap?)
class AppCatalog(private val context: Context) {
    private var snapshot: List<InstalledApp>? = null
    private var loadedAt = 0L
    private var revision = 0L
    @Synchronized fun invalidate() { revision++ }
    @Suppress("DEPRECATION")
    suspend fun load(): List<InstalledApp> = withContext(Dispatchers.IO) {
        val version = synchronized(this@AppCatalog) { revision }
        synchronized(this@AppCatalog) {
            snapshot?.takeIf { loadedAt == version }?.let { return@withContext it }
        }
        val pm = context.packageManager
        val found = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            .filter { it.activityInfo.packageName != context.packageName }
        // Icons load in a few parallel batches: on a cold start this is most of the time before Apps can show.
        val apps = coroutineScope {
            found.chunked(((found.size + 3) / 4).coerceAtLeast(1)).map { batch ->
                async {
                    batch.map { result ->
                        InstalledApp(ComponentName(result.activityInfo.packageName, result.activityInfo.name).flattenToString(),
                            result.loadLabel(pm).toString(), runCatching { result.loadIcon(pm).toBitmap(96, 96).asImageBitmap() }.getOrNull())
                    }
                }
            }.awaitAll().flatten()
        }.distinctBy { it.component }.sortedBy { it.label.lowercase() }
        synchronized(this@AppCatalog) { snapshot = apps; loadedAt = version }
        apps
    }
    fun launch(component: String) {
        val name = ComponentName.unflattenFromString(component) ?: error("Invalid app entry")
        context.startActivity(Intent.makeMainActivity(name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
