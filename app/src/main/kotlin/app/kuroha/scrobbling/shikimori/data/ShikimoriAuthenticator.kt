package app.kuroha.scrobbling.shikimori.data

import app.kuroha.scrobbling.common.data.ScrobblerAuthenticator
import app.kuroha.scrobbling.common.data.ScrobblerStorage
import app.kuroha.scrobbling.common.domain.model.ScrobblerService
import app.kuroha.scrobbling.common.domain.model.ScrobblerType
import javax.inject.Inject
import javax.inject.Provider

class ShikimoriAuthenticator @Inject constructor(
	@ScrobblerType(ScrobblerService.SHIKIMORI) storage: ScrobblerStorage,
	repositoryProvider: Provider<ShikimoriRepository>,
) : ScrobblerAuthenticator(storage, repositoryProvider)
