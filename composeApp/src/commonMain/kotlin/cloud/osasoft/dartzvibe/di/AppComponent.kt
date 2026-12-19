package cloud.osasoft.dartzvibe.di

import cloud.osasoft.dartzvibe.data.local.DartzVibeDatabase
import cloud.osasoft.dartzvibe.data.repository.AppSettingsRepository
import cloud.osasoft.dartzvibe.data.repository.AppSettingsRepositoryImpl
import cloud.osasoft.dartzvibe.data.repository.GameRepository
import cloud.osasoft.dartzvibe.data.repository.GameRepositoryImpl
import cloud.osasoft.dartzvibe.data.repository.PlayerRepository
import cloud.osasoft.dartzvibe.data.repository.PlayerRepositoryImpl
import com.russhwolf.settings.ObservableSettings
import me.tatarka.inject.annotations.Component
import me.tatarka.inject.annotations.Provides

/**
 * Main application component for dependency injection.
 *
 * Think of this like a Spring @Configuration class - it defines how
 * dependencies are created and wired together.
 *
 * Unlike Spring's runtime reflection-based DI, kotlin-inject generates
 * code at compile time, making it faster and safer.
 *
 * Usage:
 * ```
 * val database = DatabaseDriverFactory(context).createDriver().let { DartzVibeDatabase(it) }
 * val settings = SettingsFactory(context).createSettings()
 * val component = AppComponent::class.create(database, settings)
 * val repository = component.playerRepository
 * ```
 */
@Component
abstract class AppComponent(
    @get:Provides val database: DartzVibeDatabase,
    @get:Provides val settings: ObservableSettings,
) {

    /**
     * Player repository for managing player profiles.
     */
    abstract val playerRepository: PlayerRepository

    @Provides
    fun providePlayerRepository(impl: PlayerRepositoryImpl): PlayerRepository = impl

    /**
     * Game repository for managing game sessions.
     */
    abstract val gameRepository: GameRepository

    @Provides
    fun provideGameRepository(impl: GameRepositoryImpl): GameRepository = impl

    /**
     * App settings repository for user preferences.
     */
    abstract val appSettingsRepository: AppSettingsRepository

    @Provides
    fun provideAppSettingsRepository(impl: AppSettingsRepositoryImpl): AppSettingsRepository = impl
}
