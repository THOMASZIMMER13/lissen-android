package org.grakovne.lissen.persistence.preferences

import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DiagnosticsPreferences
  @Inject
  constructor(
    private val store: SecurePreferenceStore,
  ) {
    fun isActivityLoggingEnabled(): Boolean = store.getBoolean(KEY_ACTIVITY_LOGGING, true)

    fun saveActivityLoggingEnabled(value: Boolean) = store.putBoolean(KEY_ACTIVITY_LOGGING, value)

    companion object {
      private const val KEY_ACTIVITY_LOGGING = "activity_logging_enabled"
    }
  }
