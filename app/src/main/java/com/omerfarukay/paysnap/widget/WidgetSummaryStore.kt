package com.omerfarukay.paysnap.widget

import android.content.Context
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.glance.appwidget.updateAll
import com.omerfarukay.paysnap.core.constants.Currency
import com.omerfarukay.paysnap.features.groups.domain.GroupModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.widgetSummaryDataStore by preferencesDataStore(
    name = "paysnap_widget_summary",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
)

data class WidgetSummaryData(
    val groupCount: Int = 0,
    val activeGroupId: String = "",
    val activeGroupName: String = "",
    val currencyCode: String = "TRY",
    val userNetMinor: Long = 0L,
    val totalSpendingMinor: Long = 0L,
    val pendingTransfersCount: Int = 0,
    val hasFinancialSnapshot: Boolean = false,
) {
    fun formattedNet(): String {
        val currency = Currency.fromCode(currencyCode)
        val sign = if (userNetMinor > 0L) "+" else ""
        return "$sign${currency.formatMinor(userNetMinor)}"
    }

    fun formattedTotalSpending(): String = Currency.fromCode(currencyCode).formatMinor(totalSpendingMinor)
}

/**
 * Lightweight DataStore cache feeding the Jetpack Glance home-screen widget
 * with real financial balance data and quick-action target group metadata.
 */
object WidgetSummaryStore {

    private val KEY_GROUP_COUNT = intPreferencesKey("group_count")
    private val KEY_ACTIVE_GROUP_ID = stringPreferencesKey("active_group_id")
    private val KEY_ACTIVE_GROUP_NAME = stringPreferencesKey("active_group_name")
    private val KEY_CURRENCY_CODE = stringPreferencesKey("currency_code")
    private val KEY_USER_NET_MINOR = longPreferencesKey("user_net_minor")
    private val KEY_TOTAL_SPENDING_MINOR = longPreferencesKey("total_spending_minor")
    private val KEY_PENDING_TRANSFERS = intPreferencesKey("pending_transfers")
    private val KEY_HAS_SNAPSHOT = intPreferencesKey("has_snapshot")

    fun observe(context: Context): Flow<WidgetSummaryData> =
        context.widgetSummaryDataStore.data
            .catch { e ->
                if (e is IOException) emit(emptyPreferences()) else throw e
            }
            .map { prefs -> prefs.toSummaryData() }

    suspend fun read(context: Context): WidgetSummaryData = observe(context).first()

    private fun Preferences.toSummaryData(): WidgetSummaryData = WidgetSummaryData(
        groupCount = this[KEY_GROUP_COUNT] ?: 0,
        activeGroupId = this[KEY_ACTIVE_GROUP_ID].orEmpty(),
        activeGroupName = this[KEY_ACTIVE_GROUP_NAME].orEmpty(),
        currencyCode = this[KEY_CURRENCY_CODE] ?: "TRY",
        userNetMinor = this[KEY_USER_NET_MINOR] ?: 0L,
        totalSpendingMinor = this[KEY_TOTAL_SPENDING_MINOR] ?: 0L,
        pendingTransfersCount = this[KEY_PENDING_TRANSFERS] ?: 0,
        hasFinancialSnapshot = (this[KEY_HAS_SNAPSHOT] ?: 0) == 1,
    )

    suspend fun syncFromGroups(context: Context, groups: List<GroupModel>) {
        context.widgetSummaryDataStore.edit { prefs ->
            prefs[KEY_GROUP_COUNT] = groups.size
            val currentActiveId = prefs[KEY_ACTIVE_GROUP_ID].orEmpty()
            val stillExists = groups.firstOrNull { it.id == currentActiveId }
            if (groups.isEmpty()) {
                prefs[KEY_ACTIVE_GROUP_ID] = ""
                prefs[KEY_ACTIVE_GROUP_NAME] = ""
                prefs[KEY_CURRENCY_CODE] = "TRY"
                prefs[KEY_USER_NET_MINOR] = 0L
                prefs[KEY_TOTAL_SPENDING_MINOR] = 0L
                prefs[KEY_PENDING_TRANSFERS] = 0
                prefs[KEY_HAS_SNAPSHOT] = 0
            } else if (stillExists == null) {
                val fallback = groups.first()
                prefs[KEY_ACTIVE_GROUP_ID] = fallback.id
                prefs[KEY_ACTIVE_GROUP_NAME] = fallback.name
                prefs[KEY_CURRENCY_CODE] = fallback.defaultCurrency
                prefs[KEY_USER_NET_MINOR] = 0L
                prefs[KEY_TOTAL_SPENDING_MINOR] = 0L
                prefs[KEY_PENDING_TRANSFERS] = 0
                prefs[KEY_HAS_SNAPSHOT] = 0
            } else {
                prefs[KEY_ACTIVE_GROUP_NAME] = stillExists.name
            }
        }
        runCatching { PaySnapSummaryWidget().updateAll(context) }
    }

    suspend fun syncGroupBalance(
        context: Context,
        groupId: String,
        groupName: String,
        currencyCode: String,
        userNetMinor: Long,
        totalSpendingMinor: Long,
        pendingTransfersCount: Int,
    ) {
        context.widgetSummaryDataStore.edit { prefs ->
            prefs[KEY_ACTIVE_GROUP_ID] = groupId
            prefs[KEY_ACTIVE_GROUP_NAME] = groupName
            prefs[KEY_CURRENCY_CODE] = currencyCode
            prefs[KEY_USER_NET_MINOR] = userNetMinor
            prefs[KEY_TOTAL_SPENDING_MINOR] = totalSpendingMinor
            prefs[KEY_PENDING_TRANSFERS] = pendingTransfersCount
            prefs[KEY_HAS_SNAPSHOT] = 1
        }
        runCatching { PaySnapSummaryWidget().updateAll(context) }
    }

    suspend fun clear(context: Context) {
        runCatching {
            context.widgetSummaryDataStore.edit { prefs -> prefs.clear() }
            PaySnapSummaryWidget().updateAll(context)
        }
    }
}
