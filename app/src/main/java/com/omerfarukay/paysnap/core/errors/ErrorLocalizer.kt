package com.omerfarukay.paysnap.core.errors

import android.content.Context
import com.omerfarukay.paysnap.R
import java.util.Locale

fun Context.localizedErrorMessage(error: Throwable?): String {
    if (error == null) return getString(R.string.common_error)

    if (error is AppException) {
        when (error.code) {
            "permission-denied" -> return getString(R.string.error_permission_denied)
            "network-unavailable", "network-request-failed" ->
                return getString(R.string.error_network_unavailable)
            "not-found" -> return getString(R.string.error_not_found)
            "invalid-name" -> {
                return if (error.message.lowercase(Locale.ROOT).contains("group")) {
                    getString(R.string.error_group_name_length)
                } else {
                    getString(R.string.display_name_validation)
                }
            }
            "invalid-guest-name" -> return getString(R.string.guest_invalid_name)
            "guest-open-balance" -> return getString(R.string.guest_open_balance)
            "guest-limit" -> return getString(R.string.guest_limit)
            "guest-archived" -> return getString(R.string.guest_is_archived)
            "invalid-code-format" -> return getString(R.string.error_invalid_code_format)
            "invite-not-found", "invite-inactive" ->
                return getString(R.string.invalid_or_inactive_invite)
            "already-member" -> return getString(R.string.already_member_error)
            "request-already-pending", "pending-request-exists" ->
                return getString(R.string.request_already_pending_error)
            "rejection-limit-reached" -> return getString(R.string.join_request_limit_reached)
            "invalid-percentage-sum" -> return getString(R.string.error_invalid_percentage_sum)
            "invalid-amount" -> return getString(R.string.error_enter_valid_amount)
            "no-payers" -> return getString(R.string.error_select_payer)
            "negative-payer-amount", "negative-split-amount" ->
                return getString(R.string.error_negative_amount)
            "payer-sum-mismatch" -> return getString(R.string.error_payer_mismatch_generic)
            "no-participants" -> return getString(R.string.error_select_participant)
            "split-sum-mismatch" -> return getString(R.string.error_split_mismatch_generic)
            "requires-recent-login" -> return getString(R.string.delete_account_reauth_required)
            "ownership-transfer-required" ->
                return getString(R.string.delete_account_ownership_required)
            "credential-already-in-use" -> return getString(R.string.account_already_in_use_title)
            "credential-already-in-use-non-anon" -> return getString(R.string.account_already_linked_error)
            "provider-already-linked",
            "operation-not-allowed",
            "invalid-credential" -> return getString(R.string.account_link_error_generic)
            "google-sign-in-failed",
            "auth-failed",
            "sign-in-failed" -> return getString(R.string.error_sign_in_failed)
            "settlement-record-failed" ->
                return getString(R.string.error_settlement_record_failed)
            "settlement-delete-failed" ->
                return getString(R.string.error_settlement_delete_failed)
            "cannot-remove-balance" -> return getString(R.string.cannot_remove_member_balance)
            "cannot-leave-balance" -> return getString(R.string.cannot_leave_group_balance)
        }
    }

    val msg = error.message.orEmpty().lowercase(Locale.ROOT)
    return when {
        msg.contains("permission-denied") || msg.contains("permission denied") ->
            getString(R.string.error_permission_denied)
        msg.contains("network") || msg.contains("unavailable") ||
            msg.contains("socketexception") || msg.contains("connection failed") ->
            getString(R.string.error_network_unavailable)
        msg.contains("not found") || msg.contains("not-found") ->
            getString(R.string.error_not_found)
        msg.contains("valid amount") -> getString(R.string.error_enter_valid_amount)
        msg.contains("what the expense was for") || msg.contains("expense title") ->
            getString(R.string.error_enter_expense_title)
        msg.contains("at least one participant must be selected") ->
            getString(R.string.error_select_participant)
        msg.contains("who paid") -> getString(R.string.error_select_payer)
        msg.contains("positive") || msg.contains("greater than zero") ->
            getString(R.string.error_negative_amount)
        msg.contains("too many payers") -> getString(R.string.error_too_many_payers)
        msg.contains("too many participants") -> getString(R.string.error_too_many_participants)
        msg.contains("share > 0") || msg.contains("share > zero") ->
            getString(R.string.error_at_least_one_participant_share)
        msg.contains("equal 100%") -> getString(R.string.error_invalid_percentage_sum)
        msg.contains("group name must be between") || msg.contains("1 and 60 characters") ->
            getString(R.string.error_group_name_length)
        msg.contains("name between 2 and") || msg.contains("display name must be") ->
            getString(R.string.display_name_validation)
        msg.contains("already a member") -> getString(R.string.already_member_error)
        msg.contains("pending") && msg.contains("request") ->
            getString(R.string.request_already_pending_error)
        msg.contains("limit reached") || msg.contains("rejection-limit-reached") ->
            getString(R.string.join_request_limit_reached)
        msg.contains("invite code not found") || msg.contains("invalid or inactive invite") ->
            getString(R.string.invalid_or_inactive_invite)
        msg.contains("payer contributions") || msg.contains("total paid does not match") ->
            getString(R.string.error_payer_mismatch_generic)
        msg.contains("allocated splits") || msg.contains("sum of splits does not match") ->
            getString(R.string.error_split_mismatch_generic)
        msg.contains("ownership transfer required") ->
            getString(R.string.delete_account_ownership_required)
        msg.contains("cannot be removed before their balance") ->
            getString(R.string.cannot_remove_member_balance)
        msg.contains("cannot leave the group before your balance") ->
            getString(R.string.cannot_leave_group_balance)
        msg.contains("link account") || msg.contains("linking failed") ->
            getString(R.string.account_link_error_generic)
        msg.contains("settlement") && msg.contains("record") ->
            getString(R.string.error_settlement_record_failed)
        msg.contains("settlement") && msg.contains("delete") ->
            getString(R.string.error_settlement_delete_failed)
        else -> getString(R.string.common_error)
    }
}
