package com.aurelia.player.di

import android.content.Context
import androidx.room.Room
import com.aurelia.player.data.AureliaDatabase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {
    @Provides
    @Singleton
    fun provideDb(@ApplicationContext context: Context): AureliaDatabase {
        return Room.databaseBuilder(context, AureliaDatabase::class.java, "aurelia.db")
            .fallbackToDestructiveMigration()
            .build()
    }

    @Provides fun provideStatsDao(db: AureliaDatabase) = db.trackStatsDao()
    @Provides fun providePlaylistDao(db: AureliaDatabase) = db.playlistDao()
}
