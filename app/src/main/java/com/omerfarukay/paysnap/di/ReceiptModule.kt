package com.omerfarukay.paysnap.di

import android.content.Context
import androidx.room.Room
import com.omerfarukay.paysnap.features.receipts.data.ai.CloudAiConsentManager
import com.omerfarukay.paysnap.features.receipts.data.ai.GeminiReceiptServiceImpl
import com.omerfarukay.paysnap.features.receipts.data.local.PaySnapReceiptDatabase
import com.omerfarukay.paysnap.features.receipts.data.local.ScannedReceiptDao
import com.omerfarukay.paysnap.features.receipts.data.ocr.ReceiptOcrService
import com.omerfarukay.paysnap.features.receipts.domain.ai.ReceiptAiService
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object ReceiptModule {

    @Provides
    @Singleton
    fun provideReceiptDatabase(
        @ApplicationContext context: Context,
    ): PaySnapReceiptDatabase = Room.databaseBuilder(
        context,
        PaySnapReceiptDatabase::class.java,
        PaySnapReceiptDatabase.DATABASE_NAME,
    )
        .fallbackToDestructiveMigrationOnDowngrade(dropAllTables = true)
        .build()

    @Provides
    @Singleton
    fun provideScannedReceiptDao(db: PaySnapReceiptDatabase): ScannedReceiptDao =
        db.scannedReceiptDao()

    @Provides
    @Singleton
    fun provideReceiptOcrService(): ReceiptOcrService = ReceiptOcrService()

    @Provides
    @Singleton
    fun provideReceiptAiService(
        @ApplicationContext context: Context,
        consentManager: CloudAiConsentManager,
    ): ReceiptAiService = GeminiReceiptServiceImpl(context, consentManager)

    @Provides
    @Singleton
    fun provideCloudAiConsentManager(
        @ApplicationContext context: Context,
    ): CloudAiConsentManager = CloudAiConsentManager(context)
}
