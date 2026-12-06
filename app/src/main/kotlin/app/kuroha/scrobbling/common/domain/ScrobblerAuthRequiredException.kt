package app.kuroha.scrobbling.common.domain

import okio.IOException
import app.kuroha.scrobbling.common.domain.model.ScrobblerService

class ScrobblerAuthRequiredException(
	val scrobbler: ScrobblerService,
) : IOException()
