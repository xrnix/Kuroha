package app.kuroha.core.exceptions.resolve

import android.view.View
import androidx.core.util.Consumer
import androidx.fragment.app.Fragment
import com.google.android.material.snackbar.Snackbar
import app.kuroha.R
import app.kuroha.core.util.ext.HapticEffect
import app.kuroha.core.util.ext.getDisplayMessage
import app.kuroha.core.util.ext.hapticFeedback
import app.kuroha.core.util.ext.isSerializable
import app.kuroha.core.ui.util.anchorAboveNav
import org.koitharu.kotatsu.parsers.exception.ParseException

class SnackbarErrorObserver(
	host: View,
	fragment: Fragment?,
	resolver: ExceptionResolver?,
	onResolved: Consumer<Boolean>?,
) : ErrorObserver(host, fragment, resolver, onResolved) {

	constructor(
		host: View,
		fragment: Fragment?,
	) : this(host, fragment, null, null)

	override suspend fun emit(value: Throwable) {
		val snackbar = Snackbar.make(host, value.getDisplayMessage(host.context.resources), Snackbar.LENGTH_SHORT)
		snackbar.anchorAboveNav()
		if (canResolve(value)) {
			snackbar.setAction(ExceptionResolver.getResolveStringId(value)) {
				resolve(value)
			}
		}
		if (value.isSerializable()) {
			snackbar.addCopyErrorAction(value)
		}
		host.hapticFeedback(HapticEffect.REJECT)
		snackbar.show()
	}
}
