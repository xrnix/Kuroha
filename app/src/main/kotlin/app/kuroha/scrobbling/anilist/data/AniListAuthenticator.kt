package app.kuroha.scrobbling.anilist.data

import app.kuroha.scrobbling.common.data.ScrobblerAuthenticator
import app.kuroha.scrobbling.common.data.ScrobblerStorage
import app.kuroha.scrobbling.common.domain.model.ScrobblerService
import app.kuroha.scrobbling.common.domain.model.ScrobblerType
import javax.inject.Inject
import javax.inject.Provider

class AniListAuthenticator @Inject constructor(
	@ScrobblerType(ScrobblerService.ANILIST) storage: ScrobblerStorage,
	repositoryProvider: Provider<AniListRepository>,
) : ScrobblerAuthenticator(storage, repositoryProvider)
