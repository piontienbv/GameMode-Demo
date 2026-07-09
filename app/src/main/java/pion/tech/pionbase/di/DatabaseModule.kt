package pion.tech.pionbase.di

import android.content.Context
import androidx.room.Room
import androidx.room.RoomDatabase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import pion.tech.pionbase.BuildConfig
import pion.tech.pionbase.data.database.AppDatabase
import pion.tech.pionbase.data.database.dao.DummyDAO
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    @Provides
    @Singleton
    fun provideAppDatabase(
        @ApplicationContext context: Context,
    ): AppDatabase {
        val builder =
            Room
                .databaseBuilder(
                    context,
                    AppDatabase::class.java,
                    AppDatabase.DATABASE_NAME,
                ).enableMultiInstanceInvalidation()
                .setJournalMode(RoomDatabase.JournalMode.WRITE_AHEAD_LOGGING)

        // Allow destructive migration only in DEBUG builds for development.
        if (BuildConfig.DEBUG) {
            builder.fallbackToDestructiveMigration()
        } else {
            builder.fallbackToDestructiveMigrationOnDowngrade()
        }

        return builder.build()
    }

    @Provides
    fun provideDummyDao(database: AppDatabase): DummyDAO = database.dummyDAO()
}
