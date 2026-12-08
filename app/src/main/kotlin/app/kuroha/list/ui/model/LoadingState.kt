package app.kuroha.list.ui.model

object LoadingState : ListModel {

	operator fun invoke(): LoadingState = this

	override fun equals(other: Any?): Boolean = other === LoadingState

	override fun areItemsTheSame(other: ListModel): Boolean = other is LoadingState
}
