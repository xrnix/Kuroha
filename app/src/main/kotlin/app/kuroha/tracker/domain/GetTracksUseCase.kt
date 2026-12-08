package app.kuroha.tracker.domain

import app.kuroha.tracker.domain.model.MangaTracking
import javax.inject.Inject

class GetTracksUseCase @Inject constructor(
	private val repository: TrackingRepository,
) {

	suspend operator fun invoke(limit: Int): List<MangaTracking> {
		repository.updateTracks()
		return repository.getTracks(offset = 0, limit = limit)
	}

	suspend fun forCategory(categoryId: Long): List<MangaTracking> {
		return repository.getTracksForCategory(categoryId)
	}
}
