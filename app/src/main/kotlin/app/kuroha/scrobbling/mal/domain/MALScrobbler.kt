package app.kuroha.scrobbling.mal.domain

import app.kuroha.core.db.MangaDatabase
import app.kuroha.core.parser.MangaRepository
import app.kuroha.scrobbling.common.domain.Scrobbler
import app.kuroha.scrobbling.common.domain.model.ScrobblerService
import app.kuroha.scrobbling.common.domain.model.ScrobblingStatus
import app.kuroha.scrobbling.mal.data.MALRepository
import javax.inject.Inject
import javax.inject.Singleton

private const val RATING_MAX = 10f

@Singleton
class MALScrobbler @Inject constructor(
	repository: MALRepository,
	db: MangaDatabase,
	mangaRepositoryFactory: MangaRepository.Factory,
) : Scrobbler(db, ScrobblerService.MAL, repository, mangaRepositoryFactory, RATING_MAX) {

	init {
		statuses[ScrobblingStatus.PLANNED] = "plan_to_read"
		statuses[ScrobblingStatus.READING] = "reading"
		statuses[ScrobblingStatus.COMPLETED] = "completed"
		statuses[ScrobblingStatus.ON_HOLD] = "on_hold"
		statuses[ScrobblingStatus.DROPPED] = "dropped"
	}
}
