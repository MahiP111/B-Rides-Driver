package com.example.core

import android.content.Context
import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.Locale

private val Context.driverPrefsDataStore by preferencesDataStore(name = "brides_driver_prefs")

data class LocalDriverPreferences(
  val languageCode: String = "en",
  val notifyRideRequests: Boolean = true,
  val notifySubscriptionReminders: Boolean = true,
  val notifyPromotions: Boolean = false
)

class UserPreferencesRepository(private val context: Context) {
  private val keyLang = stringPreferencesKey("preferred_language")
  private val keyNotifyRides = booleanPreferencesKey("notify_ride_requests")
  private val keyNotifySub = booleanPreferencesKey("notify_subscription_reminders")
  private val keyNotifyPromo = booleanPreferencesKey("notify_promotions")

  val preferences: Flow<LocalDriverPreferences> = context.driverPrefsDataStore.data.map { prefs ->
    LocalDriverPreferences(
      languageCode = prefs[keyLang] ?: "en",
      notifyRideRequests = prefs[keyNotifyRides] ?: true,
      notifySubscriptionReminders = prefs[keyNotifySub] ?: true,
      notifyPromotions = prefs[keyNotifyPromo] ?: false
    )
  }

  suspend fun setLanguage(languageCode: String) {
    val normalized = if (languageCode == "te") "te" else "en"
    context.driverPrefsDataStore.edit { it[keyLang] = normalized }
  }

  suspend fun setNotificationPreferences(
    rideRequests: Boolean,
    subscriptionReminders: Boolean,
    promotions: Boolean
  ) {
    context.driverPrefsDataStore.edit { prefs ->
      prefs[keyNotifyRides] = rideRequests
      prefs[keyNotifySub] = subscriptionReminders
      prefs[keyNotifyPromo] = promotions
    }
  }
}

@Composable
fun rememberLocalizedContext(languageCode: String): Context {
  val baseContext = LocalContext.current
  return remember(baseContext, languageCode) {
    val locale = Locale.forLanguageTag(if (languageCode == "te") "te" else "en")
    val config = Configuration(baseContext.resources.configuration)
    config.setLocale(locale)
    baseContext.createConfigurationContext(config)
  }
}
