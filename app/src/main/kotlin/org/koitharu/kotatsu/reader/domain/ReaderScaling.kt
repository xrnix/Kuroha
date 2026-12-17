package org.koitharu.kotatsu.reader.domain

enum class ReaderUpsamplingMode(val nativeKernelId: Int) {
	BILINEAR(1),
	LANCZOS3(4),
	MITCHELL(2),
	NEAREST(0),
}

enum class ReaderDownsamplingKernel(val nativeKernelId: Int) {
	DEFAULT(-1),
	LANCZOS3(4),
	LANCZOS2(3),
	MITCHELL(2),
}
