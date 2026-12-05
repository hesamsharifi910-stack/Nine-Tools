package com.nine.tools

import android.app.Application
import com.nine.tools.core.ai.AiServiceManager
import com.nine.tools.core.ai.SecureApiKeyStore
import com.nine.tools.core.database.HistoryRepository
import com.nine.tools.core.database.NineToolsDatabase
import com.nine.tools.core.storage.NineToolsStorage
import com.nine.tools.core.storage.SettingsRepository
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader

class AppContainer(application: Application) {
    val settingsRepository: SettingsRepository by lazy { SettingsRepository(application) }
    val storage: NineToolsStorage by lazy { NineToolsStorage(application, settingsRepository) }
    val database: NineToolsDatabase by lazy { NineToolsDatabase.getInstance(application) }
    val historyRepository: HistoryRepository by lazy { HistoryRepository(database.historyDao()) }
    val secureApiKeyStore: SecureApiKeyStore by lazy { SecureApiKeyStore(application) }
    val aiServiceManager: AiServiceManager by lazy { AiServiceManager(application, secureApiKeyStore) }
}

class NineToolsApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        PDFBoxResourceLoader.init(this)
        container = AppContainer(this)
    }
}
