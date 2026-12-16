package com.omerfarukay.paysnap.features.receipts.presentation

import androidx.annotation.StringRes
import com.omerfarukay.paysnap.R
import com.omerfarukay.paysnap.features.receipts.domain.model.ReceiptPreviewField

@get:StringRes
internal val ReceiptPreviewField.message: Int
    get() = when (this) {
        ReceiptPreviewField.NAME -> R.string.receipt_preview_name
        ReceiptPreviewField.PRICE -> R.string.receipt_preview_price
        ReceiptPreviewField.ASSUMED_QUANTITY -> R.string.receipt_preview_quantity
        ReceiptPreviewField.WEIGHT -> R.string.receipt_preview_weight
        ReceiptPreviewField.DISCOUNT -> R.string.receipt_preview_discount
        ReceiptPreviewField.TOTAL -> R.string.receipt_preview_total
        ReceiptPreviewField.MISSING_ROW -> R.string.receipt_preview_missing_rows
    }
