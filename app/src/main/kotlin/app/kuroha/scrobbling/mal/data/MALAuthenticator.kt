package app.kuroha.scrobbling.mal.data

import app.kuroha.scrobbling.common.data.ScrobblerAuthenticator
import app.kuroha.scrobbling.common.data.ScrobblerStorage
import app.kuroha.scrobbling.common.domain.model.ScrobblerService
import app.kuroha.scrobbling.common.domain.model.ScrobblerType
import javax.inject.Inject
import javax.inject.Provider

class MALAuthenticator @Inject constructor(
	@ScrobblerType(ScrobblerService.MAL) storage: ScrobblerStorage,
	repositoryProvider: Provider<MALRepository>,
) : ScrobblerAuthenticator(storage, repositoryProvider)
