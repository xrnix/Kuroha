package kuroha.xrnix.upscale

/**
 * Companion add-on entry point loaded by Kuroha via createPackageContext().
 * Unlocks Anime4K GPU upscaling, Lanczos/Mitchell upsampling, downsampling kernels,
 * linear-light downsampling, and small-image stretching.
 */
object UpscaleAddonEntry {
	const val API_VERSION = 1

	@JvmStatic
	fun getApiVersion(): Int = API_VERSION
}
