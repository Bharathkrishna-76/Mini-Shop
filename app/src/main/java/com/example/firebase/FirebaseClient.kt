package com.example.firebase

import android.content.Context
import android.util.Log
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.firestoreSettings
import com.google.firebase.firestore.persistentCacheSettings
import com.google.firebase.storage.FirebaseStorage
import com.google.firebase.storage.storage

object FirebaseClient {
    private const val TAG = "FirebaseClient"

    @Volatile
    private var configuredDb: FirebaseFirestore? = null

    fun getFirestore(context: Context): FirebaseFirestore {
        configuredDb?.let { return it }
        synchronized(this) {
            configuredDb?.let { return it }
            val appCtx = context.applicationContext
            if (FirebaseApp.getApps(appCtx).isEmpty()) {
                FirebaseApp.initializeApp(appCtx)
            }
            val databaseId = appCtx.getString(R.string.firestore_database_id)
            val db = FirebaseFirestore.getInstance(databaseId)
            try {
                // Enable disk persistence (enablePersistence equivalent in modern Firestore SDK)
                db.firestoreSettings = firestoreSettings {
                    setLocalCacheSettings(
                        persistentCacheSettings { }
                    )
                }
            } catch (e: IllegalStateException) {
                Log.d(TAG, "Firestore settings already initialized: ${e.message}")
            }
            configuredDb = db
            return db
        }
    }

    fun getAuth(): FirebaseAuth = Firebase.auth

    fun getStorage(): FirebaseStorage = Firebase.storage
}
