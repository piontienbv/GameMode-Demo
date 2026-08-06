package pion.tech.pionbase.feature.gfxtool.data.storage.saf

import android.content.Context
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import pion.tech.pionbase.feature.gfxtool.domain.model.GameId
import javax.inject.Inject
import javax.inject.Singleton
import androidx.core.content.edit

@Singleton
class SafGrantStore
    @Inject
    constructor(
        @ApplicationContext context: Context,
    ) {
        private val preferences =
            context.getSharedPreferences("gfx_saf_grants", Context.MODE_PRIVATE)

        fun get(gameId: GameId): Uri? =
            preferences.getString(gameId.name, null)?.let(Uri::parse)

        fun put(
            gameId: GameId,
            uri: Uri,
        ) {
            preferences.edit { putString(gameId.name, uri.toString()) }
        }

        fun remove(gameId: GameId) {
            preferences.edit { remove(gameId.name) }
        }
    }

