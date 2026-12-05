package ru.smartwarehouse.worker

import android.app.Application
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import java.net.URI
import java.net.URISyntaxException
import java.util.Locale

internal class ConnectionSettings(
    val useServer: Boolean,
    val baseUrl: String,
    val username: String = "",
    val password: String = "",
)

internal class ConnectionViewModel(application: Application) : AndroidViewModel(application) {
    private val preferences = application.getSharedPreferences("warehouse_connection", Context.MODE_PRIVATE)

    var settings by mutableStateOf(
        ConnectionSettings(
            useServer = preferences.getBoolean("use_server", false),
            baseUrl = preferences.getString("base_url", "").orEmpty(),
        ),
    )
        private set

    fun save(updated: ConnectionSettings) {
        if (!settings.useServer && !updated.useServer) return

        preferences.edit()
            .putBoolean("use_server", updated.useServer)
            .putString("base_url", updated.baseUrl)
            .apply()
        settings = updated
    }
}

internal fun normalizeApiUrl(input: String): String? {
    val url = try {
        URI(input.trim())
    } catch (_: URISyntaxException) {
        return null
    }
    val scheme = url.scheme?.lowercase(Locale.ROOT)
    if ((scheme != "http" && scheme != "https") ||
        url.host.isNullOrEmpty() ||
        url.rawUserInfo != null || url.rawQuery != null || url.rawFragment != null ||
        url.rawAuthority.endsWith(':') || (url.port != -1 && url.port !in 1..65535)
    ) {
        return null
    }

    val path = url.rawPath.trimEnd('/').removeSuffix("/tasks").trimEnd('/')
    return URI("$scheme://${url.rawAuthority}$path").toASCIIString()
}
