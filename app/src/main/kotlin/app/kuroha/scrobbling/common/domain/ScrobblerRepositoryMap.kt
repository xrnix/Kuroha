package app.kuroha.scrobbling.common.domain

import app.kuroha.scrobbling.anilist.data.AniListRepository
import app.kuroha.scrobbling.comick.data.ComickRepository
import app.kuroha.scrobbling.common.data.ScrobblerRepository
import app.kuroha.scrobbling.common.domain.model.ScrobblerService
import app.kuroha.scrobbling.kitsu.data.KitsuRepository
import app.kuroha.scrobbling.mal.data.MALRepository
import app.kuroha.scrobbling.mangabaka.data.MangaBakaRepository
import app.kuroha.scrobbling.shikimori.data.ShikimoriRepository
import javax.inject.Inject
import javax.inject.Provider

class ScrobblerRepositoryMap @Inject constructor(
	private val shikimoriRepository: Provider<ShikimoriRepository>,
	private val aniListRepository: Provider<AniListRepository>,
	private val malRepository: Provider<MALRepository>,
	private val kitsuRepository: Provider<KitsuRepository>,
	private val mangaBakaRepository: Provider<MangaBakaRepository>,
	private val comickRepository: Provider<ComickRepository>,
) {

	operator fun get(scrobblerService: ScrobblerService): ScrobblerRepository = when (scrobblerService) {
		ScrobblerService.SHIKIMORI -> shikimoriRepository
		ScrobblerService.ANILIST -> aniListRepository
		ScrobblerService.MAL -> malRepository
		ScrobblerService.KITSU -> kitsuRepository
		ScrobblerService.MANGABAKA -> mangaBakaRepository
		ScrobblerService.COMICK -> comickRepository
	}.get()
}
