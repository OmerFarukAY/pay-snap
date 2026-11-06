package com.example.paysnap.ui.people.integration

import com.example.paysnap.domain.people.PeopleManagementState
import com.example.paysnap.ui.groups.GroupActionResult
import com.example.paysnap.ui.groups.GroupUiModel
import com.example.paysnap.ui.groups.GroupUiState
import com.example.paysnap.ui.people.PeopleActionResult
import com.example.paysnap.ui.people.PeopleFilter
import com.example.paysnap.ui.people.PeopleUiState
import com.example.paysnap.ui.people.toPeopleUiModels

/** Safe UI messages only. SQL/exception text never crosses this boundary. */
enum class PeopleGroupsProblem(val message: String) {
    LOAD_FAILED("Bilgiler yüklenemedi. Yeniden yüklemeyi dene."),
    NOT_LOADED("İşlem için bilgileri önce yeniden yüklemelisin."),
    INVALID_INPUT("Değişiklik geçerli değil. Adları, üyeleri ve seçtiğin kaydı kontrol et."),
    SAVE_FAILED("Değişiklik kaydedilemedi. Önceki kayıtlar korundu; yeniden deneyebilirsin."),
    CONFLICT("Bilgiler başka bir işlemde güncellendi. Son durumu yükledik; değişikliğini kontrol edip yeniden deneyebilirsin."),
    STALE_REQUEST("Bilgiler yeniden yüklendi. Bekleyen değişikliğini kontrol edip yeniden dene."),
    RELOAD_FAILED("Bilgiler değişmiş olabilir ve son durum okunamadı. Devam etmeden yeniden yükle."),
    CANCELLED("İşlem iptal edildi. Son durumu kontrol edip yeniden deneyebilirsin.")
}

data class PeopleGroupsOutcome(val succeeded: Boolean, val problem: PeopleGroupsProblem? = null)

/**
 * One last-confirmed domain snapshot, two projections. Preferences are presentation state.
 * A retained snapshot after a read failure is not writable: loadFailed blocks mutations.
 */
data class PeopleGroupsIntegrationState(
    val snapshot: PeopleManagementState? = null,
    val peopleQuery: String = "",
    val peopleFilter: PeopleFilter = PeopleFilter.ALL,
    val groupQuery: String = "",
    val isLoading: Boolean = true,
    val loadFailed: Boolean = false,
    val isSaving: Boolean = false,
    val peopleResult: PeopleActionResult? = null,
    val groupResult: GroupActionResult? = null,
    val problem: PeopleGroupsProblem? = null,
    internal val generation: Long = 0
) {
    val peopleUi: PeopleUiState get() = PeopleUiState(
        snapshot?.toPeopleUiModels().orEmpty(), peopleQuery, peopleFilter,
        isLoading, loadFailed, isSaving, peopleResult
    )

    val groupsUi: GroupUiState get() = GroupUiState(
        snapshot?.groups?.map { GroupUiModel(it.id, it.name, it.memberIds) }.orEmpty(),
        snapshot?.toPeopleUiModels().orEmpty(), groupQuery, isLoading, loadFailed,
        isSaving, groupResult, snapshot?.retiredGroupIds.orEmpty()
    )
}
