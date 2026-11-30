package com.omerfarukay.paysnap.features.expenses.domain

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.ConfirmationNumber
import androidx.compose.material.icons.rounded.DirectionsSubway
import androidx.compose.material.icons.rounded.FlightTakeoff
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LocalGroceryStore
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Restaurant
import androidx.compose.material.icons.rounded.ShoppingBag
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.omerfarukay.paysnap.R
import com.omerfarukay.paysnap.core.theme.AppColors

enum class ExpenseCategory(
    val id: String,
    @StringRes val labelRes: Int,
    val icon: ImageVector,
    val color: Color,
) {
    FOOD("food", R.string.category_food, Icons.Rounded.Restaurant, AppColors.CategoryFood),
    GROCERIES("groceries", R.string.category_groceries, Icons.Rounded.LocalGroceryStore, AppColors.CategoryGroceries),
    TRANSPORT("transport", R.string.category_transport, Icons.Rounded.DirectionsSubway, AppColors.CategoryTransport),
    HOME("home", R.string.category_home, Icons.Rounded.Home, AppColors.CategoryHome),
    ENTERTAINMENT("entertainment", R.string.category_entertainment, Icons.Rounded.ConfirmationNumber, AppColors.CategoryEntertainment),
    TRAVEL("travel", R.string.category_travel, Icons.Rounded.FlightTakeoff, AppColors.CategoryTravel),
    BILLS("bills", R.string.category_bills, Icons.AutoMirrored.Rounded.ReceiptLong, AppColors.CategoryBills),
    SHOPPING("shopping", R.string.category_shopping, Icons.Rounded.ShoppingBag, AppColors.CategoryShopping),
    OTHER("other", R.string.category_other, Icons.Rounded.Category, AppColors.CategoryOther);

    companion object {
        fun fromString(key: String?): ExpenseCategory {
            if (key == null) return OTHER
            return entries.firstOrNull { it.id.equals(key, ignoreCase = true) } ?: OTHER
        }
    }
}
