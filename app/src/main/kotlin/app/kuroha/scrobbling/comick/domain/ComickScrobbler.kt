package app.kuroha.scrobbling.comick.domain

import app.kuroha.core.db.MangaDatabase
import app.kuroha.core.parser.MangaRepository
import app.kuroha.scrobbling.comick.data.ComickRepository
import app.kuroha.scrobbling.common.domain.Scrobbler
import app.kuroha.scrobbling.common.domain.model.ScrobblerService
import app.kuroha.scrobbling.common.domain.model.ScrobblingStatus
import javax.inject.Inject
import javax.inject.Singleton

private const val RATING_MAX = 10f

@Singleton
class ComickScrobbler @Inject constructor(
	repository: ComickRepository,
	db: MangaDatabase,
	mangaRepositoryFactory: MangaRepository.Factory,
) : Scrobbler(db, ScrobblerService.COMICK, repository, mangaRepositoryFactory, RATING_MAX) {

	init {
		statuses[ScrobblingStatus.PLANNED] = "plan_to_read"
		statuses[ScrobblingStatus.READING] = "reading"
		statuses[ScrobblingStatus.COMPLETED] = "completed"
		statuses[ScrobblingStatus.ON_HOLD] = "on_hold"
		statuses[ScrobblingStatus.DROPPED] = "dropped"
	}
}
