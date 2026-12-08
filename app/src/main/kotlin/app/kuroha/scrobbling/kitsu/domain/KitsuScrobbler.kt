package app.kuroha.scrobbling.kitsu.domain

import app.kuroha.core.db.MangaDatabase
import app.kuroha.core.parser.MangaRepository
import app.kuroha.scrobbling.common.domain.Scrobbler
import app.kuroha.scrobbling.common.domain.model.ScrobblerService
import app.kuroha.scrobbling.common.domain.model.ScrobblingStatus
import app.kuroha.scrobbling.kitsu.data.KitsuRepository
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class KitsuScrobbler @Inject constructor(
	repository: KitsuRepository,
	db: MangaDatabase,
	mangaRepositoryFactory: MangaRepository.Factory,
) : Scrobbler(db, ScrobblerService.KITSU, repository, mangaRepositoryFactory) {

	init {
		statuses[ScrobblingStatus.PLANNED] = "planned"
		statuses[ScrobblingStatus.READING] = "current"
		statuses[ScrobblingStatus.COMPLETED] = "completed"
		statuses[ScrobblingStatus.ON_HOLD] = "on_hold"
		statuses[ScrobblingStatus.DROPPED] = "dropped"
	}
}
