package app.kuroha.scrobbling.mangabaka.data

import app.kuroha.scrobbling.common.data.ScrobblerAuthenticator
import app.kuroha.scrobbling.common.data.ScrobblerStorage
import app.kuroha.scrobbling.common.domain.model.ScrobblerService
import app.kuroha.scrobbling.common.domain.model.ScrobblerType
import javax.inject.Inject
import javax.inject.Provider

class MangaBakaAuthenticator @Inject constructor(
	@ScrobblerType(ScrobblerService.MANGABAKA) storage: ScrobblerStorage,
	repositoryProvider: Provider<MangaBakaRepository>,
) : ScrobblerAuthenticator(storage, repositoryProvider)
