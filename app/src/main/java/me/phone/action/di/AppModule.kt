package me.phone.action.di

import android.content.Context
import androidx.room.Room
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import me.phone.action.core.ai.AiCoordinator
import me.phone.action.core.execution.ExecutionEngine
import me.phone.action.core.execution.TaskOrchestrator
import me.phone.action.core.permissions.PermissionManager
import me.phone.action.core.voice.SpeechRecognizerController
import me.phone.action.core.voice.TtsController
import me.phone.action.data.datastore.CredentialStore
import me.phone.action.data.datastore.SettingsDataStore
import me.phone.action.data.db.AppDatabase
import me.phone.action.data.db.HistoryDao
import me.phone.action.data.db.MessageDao
import me.phone.action.data.db.RoutineDao
import me.phone.action.data.repository.ConversationRepository
import me.phone.action.data.repository.HistoryRepository
import me.phone.action.data.repository.RoutineRepository
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): AppDatabase =
        Room.databaseBuilder(context, AppDatabase::class.java, "phone_action.db")
            .fallbackToDestructiveMigration()
            .build()

    @Provides fun provideMessageDao(db: AppDatabase): MessageDao = db.messageDao()
    @Provides fun provideHistoryDao(db: AppDatabase): HistoryDao = db.historyDao()
    @Provides fun provideRoutineDao(db: AppDatabase): RoutineDao = db.routineDao()

    @Provides @Singleton
    fun provideConversationRepo(dao: MessageDao): ConversationRepository = ConversationRepository(dao)

    @Provides @Singleton
    fun provideHistoryRepo(dao: HistoryDao): HistoryRepository = HistoryRepository(dao)

    @Provides @Singleton
    fun provideRoutineRepo(dao: RoutineDao): RoutineRepository = RoutineRepository(dao)

    @Provides @Singleton
    fun provideSettingsDataStore(@ApplicationContext context: Context): SettingsDataStore =
        SettingsDataStore(context)

    @Provides @Singleton
    fun provideCredentialStore(@ApplicationContext context: Context): CredentialStore =
        CredentialStore(context)

    @Provides @Singleton
    fun providePermissionManager(@ApplicationContext context: Context): PermissionManager =
        PermissionManager(context)

    @Provides @Singleton
    fun provideApkUpdateManager(
        @ApplicationContext context: Context,
        settings: SettingsDataStore
    ): me.phone.action.core.update.ApkUpdateManager =
        me.phone.action.core.update.ApkUpdateManager(context, settings)

    @Provides @Singleton
    fun provideAiCoordinator(
        @ApplicationContext context: Context,
        settings: SettingsDataStore,
        credentials: CredentialStore
    ): AiCoordinator = AiCoordinator(context, settings, credentials)

    @Provides @Singleton
    fun provideExecutionEngine(
        @ApplicationContext context: Context,
        pm: PermissionManager
    ): ExecutionEngine = ExecutionEngine(context, pm)

    @Provides @Singleton
    fun provideSpeechRecognizer(@ApplicationContext context: Context): SpeechRecognizerController =
        SpeechRecognizerController(context)

    @Provides @Singleton
    fun provideTts(@ApplicationContext context: Context): TtsController = TtsController(context)

    @Provides @Singleton
    fun provideTaskOrchestrator(
        @ApplicationContext context: Context,
        settings: SettingsDataStore,
        credentials: CredentialStore,
        ai: AiCoordinator,
        pm: PermissionManager,
        engine: ExecutionEngine,
        conversationRepo: ConversationRepository,
        historyRepo: HistoryRepository,
        routineRepo: RoutineRepository,
        speech: SpeechRecognizerController,
        tts: TtsController
    ): TaskOrchestrator = TaskOrchestrator(
        context, settings, credentials, ai, pm, engine,
        conversationRepo, historyRepo, routineRepo, speech, tts
    )
}
