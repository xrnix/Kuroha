package app.kuroha.scrobbling.kitsu.data

import app.kuroha.scrobbling.common.data.ScrobblerAuthenticator
import app.kuroha.scrobbling.common.data.ScrobblerStorage
import app.kuroha.scrobbling.common.domain.model.ScrobblerService
import app.kuroha.scrobbling.common.domain.model.ScrobblerType
import javax.inject.Inject
import javax.inject.Provider

class KitsuAuthenticator @Inject constructor(
	@ScrobblerType(ScrobblerService.KITSU) storage: ScrobblerStorage,
	repositoryProvider: Provider<KitsuRepository>,
) : ScrobblerAuthenticator(storage, repositoryProvider)
