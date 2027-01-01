package com.example.core.firebase

import android.content.Context
import android.util.Log
import com.google.firebase.FirebaseApp

private const val TAG = "FirebaseConfigGuard"
private const val WEB_CLIENT_ID_RES = "default_web_client_id"
private const val FIRESTORE_DB_ID_RES = "firestore_database_id"

data class FirebaseConfigStatus(
    val firebaseInitialized: Boolean,
    val hasWebClientId: Boolean,
    val hasFirestoreDatabaseId: Boolean,
    val missingItems: List<String>
) {
    val isReady: Boolean
        get() = firebaseInitialized && hasWebClientId && hasFirestoreDatabaseId
}

/**
 * Safely checks whether real Firebase configuration (from app/google-services.json and
 * firebase_applet_config.xml) is present and initialized before touching Firebase.auth or Firestore.
 * Uses dynamic resource lookup so a missing google-services.json neither breaks compilation nor
 * shadows generated values with an empty placeholder string in strings.xml.
 */
object FirebaseConfigGuard {

    fun getStringResOrNull(context: Context, resName: String): String? {
        val resId = context.resources.getIdentifier(resName, "string", context.packageName)
        if (resId == 0) return null
        return try {
            context.getString(resId).trim().ifBlank { null }
        } catch (_: Exception) {
            null
        }
    }

    fun getWebClientId(context: Context): String? = getStringResOrNull(context, WEB_CLIENT_ID_RES)

    fun getFirestoreDatabaseId(context: Context): String? =
        getStringResOrNull(context, FIRESTORE_DB_ID_RES)

    fun checkStatus(context: Context): FirebaseConfigStatus {
        val appInitialized = try {
            FirebaseApp.getApps(context).isNotEmpty() || FirebaseApp.initializeApp(context) != null
        } catch (e: Exception) {
            Log.w(TAG, "FirebaseApp unavailable: ${e.message}")
            false
        }

        val webClientId = getWebClientId(context)
        val dbId = getFirestoreDatabaseId(context)

        val missing = buildList {
            if (!appInitialized) {
                add("app/google-services.json for package com.aistudio.reelsflow.vqkrmx (project gen-lang-client-0578789862)")
            }
            if (webClientId.isNullOrBlank()) {
                add("Web OAuth client ID (default_web_client_id generated from google-services.json)")
            }
            if (dbId.isNullOrBlank()) {
                add("Firestore database ID (firestore_database_id in firebase_applet_config.xml)")
            }
        }

        return FirebaseConfigStatus(
            firebaseInitialized = appInitialized,
            hasWebClientId = !webClientId.isNullOrBlank(),
            hasFirestoreDatabaseId = !dbId.isNullOrBlank(),
            missingItems = missing
        )
    }
}
